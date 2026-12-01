package de.tum.cit.aet.sjmreviewer.service;

import de.tum.cit.aet.sjmreviewer.bridge.PythonBridge;
import de.tum.cit.aet.sjmreviewer.bridge.PythonBridge.BridgeException;
import de.tum.cit.aet.sjmreviewer.config.AppProperties;
import de.tum.cit.aet.sjmreviewer.domain.MapReview;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.CriterionLevel;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.MapSummary;
import de.tum.cit.aet.sjmreviewer.repository.MapReviewRepository;
import de.tum.cit.aet.sjmreviewer.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class ExportService {

	private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

	private static final DateTimeFormatter ADDED = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(BERLIN);

	private static final Logger log = LoggerFactory.getLogger(ExportService.class);

	private final MapService mapService;

	private final MapReviewRepository reviews;

	private final PythonBridge bridge;

	private final ObjectMapper json;

	private final AppProperties props;

	public ExportService(MapService mapService, MapReviewRepository reviews, PythonBridge bridge, ObjectMapper json,
			AppProperties props) {
		this.mapService = mapService;
		this.reviews = reviews;
		this.bridge = bridge;
		this.json = json;
		this.props = props;
	}

	public record Export(String filename, byte[] bytes) {
	}

	public record Level(Integer model, boolean unsure, Integer yours, String note) {
	}

	public record Row(String source, String team, int version, String added, Map<String, Level> criteria) {
	}

	public Export export(String source) {
		String only = source == null || source.isBlank() ? null : source;
		List<MapSummary> list = new ArrayList<>(mapService.list(only));
		list.sort(Comparator.comparing(MapSummary::source, String.CASE_INSENSITIVE_ORDER)
				.thenComparing(MapSummary::team, String.CASE_INSENSITIVE_ORDER));
		Map<Long, Map<String, MapReview>> notes = new LinkedHashMap<>();
		List<Long> latest = list.stream().map(MapSummary::latestVersionId).toList();
		if (!latest.isEmpty()) {
			for (MapReview r : reviews.findByVersionIdIn(latest)) {
				notes.computeIfAbsent(r.getVersionId(), k -> new LinkedHashMap<>()).put(r.getCriterion(), r);
			}
		}
		List<Row> rows = new ArrayList<>();
		for (MapSummary m : list) {
			Map<String, MapReview> mapNotes = notes.getOrDefault(m.latestVersionId(), Map.of());
			Map<String, Level> criteria = new LinkedHashMap<>();
			for (CriterionLevel l : m.levels()) {
				MapReview review = mapNotes.get(l.criterion());
				criteria.put(l.criterion(), new Level(l.model(), l.unsure(), l.yours(), review == null ? "" : review.getNote()));
			}
			rows.add(new Row(m.source(), m.team(), m.versionNumber(), ADDED.format(m.addedAt()), criteria));
		}
		Path out = null;
		try {
			Path dir = props.dataDir().resolve("exports");
			Files.createDirectories(dir);
			out = Files.createTempFile(dir, "scores-", ".xlsx");
			bridge.exportXlsx(json.writeValueAsString(Map.of("rows", rows)), out);
			return new Export(filename(only), Files.readAllBytes(out));
		}
		catch (IOException | BridgeException e) {
			log.warn("Export failed: {}", e.getMessage());
			throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "The export could not be written. Try again.");
		}
		finally {
			if (out != null) {
				try {
					Files.deleteIfExists(out);
				}
				catch (IOException e) {
					log.warn("Export file {} could not be deleted: {}", out.getFileName(), e.getMessage());
				}
			}
		}
	}

	static String filename(String source) {
		String part = source == null ? "all"
				: source.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
		return "sjm-scores-" + (part.isEmpty() ? "source" : part) + "-" + LocalDate.now(BERLIN) + ".xlsx";
	}
}
