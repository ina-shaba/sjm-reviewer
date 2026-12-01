package de.tum.cit.aet.sjmreviewer.service;

import de.tum.cit.aet.sjmreviewer.bridge.PythonBridge;
import de.tum.cit.aet.sjmreviewer.bridge.PythonBridge.BridgeException;
import de.tum.cit.aet.sjmreviewer.config.AppProperties;
import de.tum.cit.aet.sjmreviewer.domain.MapVersion;
import de.tum.cit.aet.sjmreviewer.domain.TeamMap;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ExistingMap;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ImportChoice;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ImportConfirm;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ImportFile;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ImportPreview;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ImportResult;
import de.tum.cit.aet.sjmreviewer.repository.MapVersionRepository;
import de.tum.cit.aet.sjmreviewer.repository.TeamMapRepository;
import de.tum.cit.aet.sjmreviewer.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import jakarta.annotation.PreDestroy;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

@Service
public class ImportService {

	public static final String DEFAULT_SOURCE = "Unsorted";

	// stays below Tomcat's default of 50 parts per upload
	static final int MAX_FILES = 40;

	static final int MAX_NAME = 200;

	private static final long MAX_BYTES = 10L * 1024 * 1024;

	private static final Duration KEEP = Duration.ofHours(2);

	private static final String EXPIRED = "This import has expired. Add the files again.";

	private static final String UNREADABLE = "The file could not be read. Export it once more and add it again.";

	private static final Logger log = LoggerFactory.getLogger(ImportService.class);

	private final Map<String, Pending> pending = new ConcurrentHashMap<>();

	private final ExecutorService readers = Executors.newFixedThreadPool(4);

	private final AppProperties props;

	private final PythonBridge bridge;

	private final ObjectMapper json;

	private final TeamMapRepository maps;

	private final MapVersionRepository versions;

	private final CheckQueue queue;

	private final TransactionTemplate tx;

	public ImportService(AppProperties props, PythonBridge bridge, ObjectMapper json, TeamMapRepository maps,
			MapVersionRepository versions, CheckQueue queue, TransactionTemplate tx) {
		this.props = props;
		this.bridge = bridge;
		this.json = json;
		this.maps = maps;
		this.versions = versions;
		this.queue = queue;
		this.tx = tx;
	}

	record PendingFile(String fileId, String filename, String extension, Path upload, Path converted, JsonNode info,
			String error) {
	}

	record Pending(String id, Instant created, Path dir, Map<String, PendingFile> files) {
	}

	private enum Outcome {
		ADDED, NEW_VERSION, UNCHANGED
	}

	public ImportPreview start(List<MultipartFile> uploads, String source) {
		if (uploads == null || uploads.isEmpty()) {
			throw ApiException.badRequest("Choose at least one file.");
		}
		if (uploads.size() > MAX_FILES) {
			throw ApiException.badRequest("Add at most " + MAX_FILES + " files at once.");
		}
		String label = source(source);
		String id = UUID.randomUUID().toString();
		Path dir = props.dataDir().resolve("imports").resolve(id);
		Map<String, PendingFile> files = new LinkedHashMap<>();
		try {
			Files.createDirectories(dir);
			List<Future<PendingFile>> reading = new ArrayList<>();
			for (int i = 0; i < uploads.size(); i++) {
				MultipartFile upload = uploads.get(i);
				String fileId = "f" + (i + 1);
				String filename = cleanName(upload.getOriginalFilename());
				String extension = extension(filename);
				String problem = !extension.equals("csv") && !extension.equals("xlsx")
						? "This is not a CSV or Excel file. Export the map from FigJam as CSV, or add the .xlsx file."
						: upload.getSize() > MAX_BYTES ? "The file is larger than 10 MB. Add only the map."
								: upload.isEmpty() ? "The file is empty." : null;
				if (problem != null) {
					reading.add(CompletableFuture.completedFuture(
							new PendingFile(fileId, filename, extension, null, null, null, problem)));
					continue;
				}
				Path stored = dir.resolve(fileId + "." + extension);
				try (InputStream in = upload.getInputStream()) {
					Files.copy(in, stored, StandardCopyOption.REPLACE_EXISTING);
				}
				Path converted = dir.resolve(fileId + ".map.xlsx");
				reading.add(readers.submit(() -> read(fileId, filename, extension, stored, converted)));
			}
			for (Future<PendingFile> future : reading) {
				PendingFile file = future.get();
				files.put(file.fileId(), file);
			}
		}
		catch (IOException | ExecutionException e) {
			deleteDir(dir);
			log.error("Import {} could not be stored: {}", id, e.getMessage());
			throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "The files could not be stored. Try again.");
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			deleteDir(dir);
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The server is stopping. Try again in a minute.");
		}
		pending.put(id, new Pending(id, Instant.now(), dir, files));
		return describe(id, files, label, Map.of());
	}

	public ImportPreview preview(String importId, ImportConfirm body) {
		Pending p = pending.get(importId);
		if (p == null) {
			throw ApiException.notFound(EXPIRED);
		}
		return describe(p.id(), p.files(), source(body == null ? null : body.source()), teams(body));
	}

	public ImportResult confirm(String importId, ImportConfirm body) {
		String source = source(body == null ? null : body.source());
		Map<String, ImportChoice> choices = new HashMap<>();
		if (body != null && body.files() != null) {
			for (ImportChoice choice : body.files()) {
				if (choice != null && choice.fileId() != null) {
					choices.putIfAbsent(choice.fileId(), choice);
				}
			}
		}
		Pending p = pending.remove(importId);
		if (p == null) {
			throw ApiException.notFound(EXPIRED);
		}
		int added = 0;
		int newVersions = 0;
		int unchanged = 0;
		int skipped = 0;
		try {
			for (PendingFile f : p.files().values()) {
				ImportChoice choice = choices.get(f.fileId());
				if (choice == null || !choice.include() || f.info() == null) {
					skipped++;
					continue;
				}
				String team = team(f, choice.team());
				Outcome outcome;
				try {
					outcome = tx.execute(status -> save(f, source, team));
				}
				catch (DataIntegrityViolationException e) {
					// another import saved this team at the same moment, so look again
					outcome = tx.execute(status -> save(f, source, team));
				}
				if (outcome == Outcome.ADDED) {
					added++;
				}
				else if (outcome == Outcome.NEW_VERSION) {
					newVersions++;
				}
				else {
					unchanged++;
				}
			}
		}
		catch (RuntimeException e) {
			log.error("Import {} stopped after {} new maps and {} new versions: {}", importId, added, newVersions,
					e.getMessage());
			throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR,
					"Not all maps could be saved. Add the files again: maps that were saved are recognised and not saved twice.");
		}
		finally {
			deleteDir(p.dir());
		}
		log.info("Import {}: {} new maps, {} new versions, {} unchanged, {} skipped", importId, added, newVersions,
				unchanged, skipped);
		return new ImportResult(added, newVersions, unchanged, skipped);
	}

	public void cancel(String importId) {
		Pending p = pending.remove(importId);
		if (p != null) {
			deleteDir(p.dir());
		}
	}

	@Scheduled(fixedDelay = 15 * 60 * 1000)
	public void dropExpired() {
		Instant limit = Instant.now().minus(KEEP);
		pending.values().removeIf(p -> {
			if (p.created().isBefore(limit)) {
				deleteDir(p.dir());
				return true;
			}
			return false;
		});
	}

	@EventListener(ApplicationReadyEvent.class)
	public void dropLeftovers() {
		deleteDir(props.dataDir().resolve("imports"));
	}

	@PreDestroy
	public void stop() {
		readers.shutdownNow();
	}

	private PendingFile read(String fileId, String filename, String extension, Path upload, Path converted) {
		try {
			JsonNode info = bridge.importMap(upload, converted);
			if (info.get("grid") == null || !info.get("grid").isObject() || hash(info).isEmpty()
					|| !Files.isRegularFile(converted)) {
				log.warn("Import of file {} gave an incomplete answer", fileId);
				return new PendingFile(fileId, filename, extension, upload, null, null, UNREADABLE);
			}
			return new PendingFile(fileId, filename, extension, upload, converted, info, null);
		}
		catch (BridgeException e) {
			boolean format = "map_format".equals(e.getKind());
			if (!format) {
				log.warn("Import of file {} failed: {}", fileId, e.getMessage());
			}
			return new PendingFile(fileId, filename, extension, upload, null, null,
					format && e.getMessage() != null && !e.getMessage().isBlank() ? e.getMessage() : UNREADABLE);
		}
		catch (RuntimeException e) {
			log.warn("Import of file {} failed: {}", fileId, e.getMessage());
			return new PendingFile(fileId, filename, extension, upload, null, null, UNREADABLE);
		}
	}

	private ImportPreview describe(String id, Map<String, PendingFile> files, String source, Map<String, String> teams) {
		List<ImportFile> out = new ArrayList<>();
		for (PendingFile f : files.values()) {
			out.add(describe(f, source, teams.get(f.fileId())));
		}
		return new ImportPreview(id, out);
	}

	private ImportFile describe(PendingFile f, String source, String override) {
		if (f.info() == null) {
			return new ImportFile(f.fileId(), f.filename(), stem(f.filename()), 0, 0, 0, List.of(), List.of(), f.error(),
					null, false);
		}
		String team = team(f, override);
		ExistingMap existing = null;
		boolean unchanged = false;
		Optional<TeamMap> found = maps.findFirstBySourceIgnoreCaseAndTeamIgnoreCaseOrderByIdAsc(source, team);
		if (found.isPresent()) {
			existing = new ExistingMap(found.get().getId(), found.get().getTeam());
			unchanged = versions.findFirstByMapIdOrderByNumberDesc(found.get().getId())
					.map(v -> v.getContentHash().equals(hash(f.info()))).orElse(false);
		}
		return new ImportFile(f.fileId(), f.filename(), team, Nodes.items(f.info(), "phases").size(),
				Nodes.items(f.info(), "groups").size(), Nodes.items(f.info(), "layers").size(),
				Nodes.texts(f.info(), "warnings"), Nodes.texts(f.info(), "problems"), null, existing, unchanged);
	}

	private Outcome save(PendingFile f, String source, String team) {
		String hash = hash(f.info());
		Optional<TeamMap> existing = maps.findFirstBySourceIgnoreCaseAndTeamIgnoreCaseOrderByIdAsc(source, team);
		TeamMap map;
		int number;
		Outcome outcome;
		if (existing.isPresent()) {
			map = existing.get();
			Optional<MapVersion> last = versions.findFirstByMapIdOrderByNumberDesc(map.getId());
			if (last.isPresent() && last.get().getContentHash().equals(hash)) {
				return Outcome.UNCHANGED;
			}
			number = last.map(v -> v.getNumber() + 1).orElse(1);
			outcome = Outcome.NEW_VERSION;
		}
		else {
			map = maps.save(new TeamMap(team, source));
			number = 1;
			outcome = Outcome.ADDED;
		}
		String stored = keep(f, map.getId(), number);
		MapVersion version = versions.save(new MapVersion(map.getId(), number, f.filename(), stored, hash,
				json.writeValueAsString(f.info().get("grid")), json.writeValueAsString(summary(f.info()))));
		queue.add(version, Nodes.texts(f.info(), "problems").isEmpty());
		return outcome;
	}

	private String keep(PendingFile f, Long mapId, int number) {
		String name = "v" + number + "-" + UUID.randomUUID();
		String relative = "maps/" + mapId + "/" + name + ".xlsx";
		Path dir = props.dataDir().resolve("maps").resolve(String.valueOf(mapId));
		Path map = props.dataDir().resolve(relative);
		Path original = dir.resolve(name + "-original." + f.extension());
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

			private boolean committing;

			@Override
			public void beforeCommit(boolean readOnly) {
				committing = true;
			}

			@Override
			public void afterCompletion(int status) {
				if (status == STATUS_ROLLED_BACK && !committing) {
					deleteQuietly(map);
					deleteQuietly(original);
				}
			}
		});
		try {
			Files.createDirectories(dir);
			Files.copy(f.converted(), map);
			Files.copy(f.upload(), original);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return relative;
	}

	private static void deleteQuietly(Path file) {
		try {
			Files.deleteIfExists(file);
		}
		catch (IOException e) {
			log.warn("File {} could not be deleted: {}", file.getFileName(), e.getMessage());
		}
	}

	private static Map<String, JsonNode> summary(JsonNode info) {
		Map<String, JsonNode> out = new LinkedHashMap<>();
		for (String field : List.of("team", "phases", "groups", "layers", "warnings", "problems")) {
			JsonNode value = info.get(field);
			if (value != null) {
				out.put(field, value);
			}
		}
		return out;
	}

	private static String hash(JsonNode info) {
		return Nodes.text(info, "content_hash", "");
	}

	static String team(PendingFile f, String override) {
		String team = oneLine(override == null || override.isBlank() ? Nodes.text(f.info(), "team", "") : override);
		if (team.isEmpty()) {
			team = stem(f.filename());
		}
		return team.length() > MAX_NAME ? team.substring(0, MAX_NAME).strip() : team;
	}

	private static Map<String, String> teams(ImportConfirm body) {
		Map<String, String> out = new HashMap<>();
		if (body != null && body.files() != null) {
			for (ImportChoice choice : body.files()) {
				if (choice != null && choice.fileId() != null && choice.team() != null) {
					out.putIfAbsent(choice.fileId(), choice.team());
				}
			}
		}
		return out;
	}

	static String source(String raw) {
		String source = oneLine(raw);
		if (source.length() > MAX_NAME) {
			throw ApiException.badRequest("Keep the source under " + MAX_NAME + " characters.");
		}
		return source.isEmpty() ? DEFAULT_SOURCE : source;
	}

	static String oneLine(String raw) {
		return raw == null ? "" : raw.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").strip();
	}

	static String cleanName(String filename) {
		String name = filename == null ? "" : filename;
		name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
		name = name.replaceAll("\\p{Cntrl}", "").strip();
		if (name.isEmpty()) {
			return "map";
		}
		return name.length() > MAX_NAME ? name.substring(name.length() - MAX_NAME) : name;
	}

	static String extension(String filename) {
		int dot = filename.lastIndexOf('.');
		return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
	}

	static String stem(String filename) {
		int dot = filename.lastIndexOf('.');
		String stem = (dot <= 0 ? filename : filename.substring(0, dot)).strip();
		return stem.isEmpty() ? "Team" : stem;
	}

	private static void deleteDir(Path dir) {
		if (dir == null || !Files.isDirectory(dir)) {
			return;
		}
		try (Stream<Path> paths = Files.walk(dir)) {
			paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
		}
		catch (IOException e) {
			log.warn("Folder {} could not be deleted: {}", dir.getFileName(), e.getMessage());
		}
	}
}
