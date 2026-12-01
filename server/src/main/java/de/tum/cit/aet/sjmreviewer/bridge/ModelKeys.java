package de.tum.cit.aet.sjmreviewer.bridge;

import de.tum.cit.aet.sjmreviewer.config.AppProperties;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import jakarta.annotation.PostConstruct;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

@Component
public class ModelKeys {

	public record Saved(String key, Instant savedAt) {
	}

	public record KeyFile(Map<String, Saved> keys) {
	}

	private final Path file;

	private final Path older;

	private final ObjectMapper json;

	public ModelKeys(AppProperties props, ObjectMapper json) {
		this.file = props.dataDir().resolve("model-keys.json");
		this.older = props.dataDir().resolve("model-key");
		this.json = json;
	}

	@PostConstruct
	public void clearLeftovers() {
		Path dir = file.getParent();
		if (!Files.isDirectory(dir)) {
			return;
		}
		try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "model*.tmp")) {
			for (Path leftover : files) {
				Files.deleteIfExists(leftover);
			}
			Files.deleteIfExists(older);
		}
		catch (IOException e) {
			// tried again on the next start
		}
	}

	public Optional<Saved> savedFor(String baseUrl) {
		return Optional.ofNullable(read().get(id(baseUrl))).filter(s -> s.key() != null && !s.key().isBlank());
	}

	public synchronized void save(String baseUrl, String key) {
		Map<String, Saved> keys = new TreeMap<>(read());
		keys.put(id(baseUrl), new Saved(key, Instant.now()));
		replace(file, json.writeValueAsString(new KeyFile(keys)));
	}

	public synchronized void delete(String baseUrl) {
		Map<String, Saved> keys = new TreeMap<>(read());
		if (keys.remove(id(baseUrl)) != null) {
			replace(file, json.writeValueAsString(new KeyFile(keys)));
		}
	}

	private Map<String, Saved> read() {
		try {
			KeyFile saved = json.readValue(Files.readString(file, StandardCharsets.UTF_8), KeyFile.class);
			return saved == null || saved.keys() == null ? Map.of() : saved.keys();
		}
		catch (NoSuchFileException e) {
			return Map.of();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String id(String baseUrl) {
		return ModelSettings.address(baseUrl).toLowerCase(Locale.ROOT);
	}

	static void replace(Path file, String content) {
		try {
			Files.createDirectories(file.getParent());
			Path tmp = Files.createTempFile(file.getParent(), file.getFileName() + "-", ".tmp");
			try {
				Files.writeString(tmp, content, StandardCharsets.UTF_8);
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			}
			finally {
				Files.deleteIfExists(tmp);
			}
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
