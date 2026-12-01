package de.tum.cit.aet.sjmreviewer.bridge;

import de.tum.cit.aet.sjmreviewer.config.AppProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Optional;

@Component
public class ModelSettings {

	public record Connection(String baseUrl, String model, String key) {
	}

	public record Choice(String baseUrl, String model) {
	}

	private final Path file;

	private final ModelKeys keys;

	private final ObjectMapper json;

	private final String serverBaseUrl;

	private final String serverModel;

	private final String serverKey;

	public ModelSettings(AppProperties props, ModelKeys keys, ObjectMapper json,
			@Value("${LLM_BASE_URL:}") String serverBaseUrl, @Value("${LLM_MODEL:}") String serverModel,
			@Value("${LLM_API_KEY:}") String serverKey) {
		this.file = props.dataDir().resolve("model.json");
		this.keys = keys;
		this.json = json;
		this.serverBaseUrl = isBlank(serverBaseUrl) ? "http://localhost:1234/v1" : address(serverBaseUrl);
		this.serverModel = isBlank(serverModel) ? "openai/gpt-oss-20b" : serverModel.strip();
		this.serverKey = isBlank(serverKey) ? "" : serverKey.strip();
	}

	public Connection inUse() {
		Optional<Choice> chosen = chosen();
		String baseUrl = chosen.map(Choice::baseUrl).orElse(serverBaseUrl);
		return new Connection(baseUrl, chosen.map(Choice::model).orElse(serverModel), keyFor(baseUrl).orElse(null));
	}

	public boolean chosenInApp() {
		return chosen().isPresent();
	}

	public Optional<String> keyFor(String baseUrl) {
		return keys.savedFor(baseUrl).map(ModelKeys.Saved::key)
				.or(() -> serverKeyFits(baseUrl) ? Optional.of(serverKey) : Optional.empty());
	}

	public String keySource(String baseUrl) {
		if (keys.savedFor(baseUrl).isPresent()) {
			return "app";
		}
		return serverKeyFits(baseUrl) ? "server" : "none";
	}

	public void choose(String baseUrl, String model) {
		ModelKeys.replace(file, json.writeValueAsString(new Choice(address(baseUrl), model)));
	}

	private boolean serverKeyFits(String baseUrl) {
		return !serverKey.isEmpty() && same(baseUrl, serverBaseUrl);
	}

	private static boolean isBlank(String setting) {
		return setting == null || setting.isBlank();
	}

	private Optional<Choice> chosen() {
		try {
			Choice c = json.readValue(Files.readString(file, StandardCharsets.UTF_8), Choice.class);
			return c == null || c.baseUrl() == null || c.baseUrl().isBlank() || c.model() == null || c.model().isBlank()
					? Optional.empty() : Optional.of(c);
		}
		catch (NoSuchFileException e) {
			return Optional.empty();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public static String address(String baseUrl) {
		return baseUrl == null ? "" : baseUrl.strip().replaceAll("/+$", "");
	}

	public static boolean same(String a, String b) {
		return address(a).equalsIgnoreCase(address(b));
	}

	public static String host(String baseUrl) {
		try {
			String authority = new URI(address(baseUrl)).getRawAuthority();
			return authority == null ? address(baseUrl) : authority;
		}
		catch (URISyntaxException e) {
			return address(baseUrl);
		}
	}
}
