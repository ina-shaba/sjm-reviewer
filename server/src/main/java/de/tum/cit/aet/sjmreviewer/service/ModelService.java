package de.tum.cit.aet.sjmreviewer.service;

import de.tum.cit.aet.sjmreviewer.bridge.ModelKeys;
import de.tum.cit.aet.sjmreviewer.bridge.ModelSettings;
import de.tum.cit.aet.sjmreviewer.bridge.ModelSettings.Connection;
import de.tum.cit.aet.sjmreviewer.bridge.PythonBridge;
import de.tum.cit.aet.sjmreviewer.bridge.PythonBridge.BridgeException;
import de.tum.cit.aet.sjmreviewer.config.AppProperties;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ModelOffer;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ModelServer;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ModelStatus;
import de.tum.cit.aet.sjmreviewer.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class ModelService {

	static final int MAX_KEY_LENGTH = 500;

	static final int MAX_ADDRESS_LENGTH = 500;

	static final int MAX_MODEL_LENGTH = 200;

	private static final Logger log = LoggerFactory.getLogger(ModelService.class);

	private final PythonBridge bridge;

	private final ModelSettings settings;

	private final ModelKeys keys;

	private final CheckQueue queue;

	private final List<ModelServer> servers;

	public ModelService(PythonBridge bridge, ModelSettings settings, ModelKeys keys, CheckQueue queue,
			AppProperties props) {
		this.bridge = bridge;
		this.settings = settings;
		this.keys = keys;
		this.queue = queue;
		this.servers = List.of(new ModelServer("Logos", ModelSettings.address(props.logosUrl()), true),
				new ModelServer("LM Studio", ModelSettings.address(props.lmStudioUrl()), false));
	}

	public ModelStatus status() {
		Connection inUse = settings.inUse();
		return status(inUse, ask(inUse));
	}

	public ModelOffer offer(String baseUrl, String key) {
		String address = address(baseUrl);
		String newKey = newKey(key);
		Answer answer = ask(connection(address, "", newKey));
		return new ModelOffer(ModelSettings.host(address), answer.ok(), answer.ok() ? null : answer.message(),
				answer.models(), newKey != null ? "new" : settings.keySource(address),
				keys.savedFor(address).map(s -> ending(s.key())).orElse(null));
	}

	public ModelStatus choose(String baseUrl, String model, String key) {
		String address = address(baseUrl);
		String chosen = model == null ? "" : model.strip();
		if (!looksLikeModel(chosen)) {
			throw ApiException.badRequest("Choose a model first.");
		}
		String newKey = newKey(key);
		Answer answer = ask(connection(address, chosen, newKey));
		if ("key".equals(answer.problem()) || "model".equals(answer.problem())) {
			throw ApiException.badRequest(answer.message() + " Nothing was saved.");
		}
		if (newKey != null) {
			keys.save(address, newKey);
		}
		settings.choose(address, chosen);
		if (answer.ok()) {
			int restarted = queue.restartFailed();
			if (restarted > 0) {
				log.info("New model settings were saved; {} failed checks are queued again", restarted);
			}
		}
		return status(settings.inUse(), answer);
	}

	public ModelStatus deleteKey() {
		keys.delete(settings.inUse().baseUrl());
		return status();
	}

	static boolean looksLikeKey(String key) {
		return key.length() <= MAX_KEY_LENGTH && visible(key);
	}

	static boolean looksLikeAddress(String address) {
		if (address.isEmpty() || address.length() > MAX_ADDRESS_LENGTH || !visible(address)) {
			return false;
		}
		try {
			URI uri = new URI(address);
			String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
			return (scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null
					&& uri.getRawUserInfo() == null;
		}
		catch (URISyntaxException e) {
			return false;
		}
	}

	static boolean looksLikeModel(String model) {
		return !model.isEmpty() && model.length() <= MAX_MODEL_LENGTH && visible(model);
	}

	// no ending for short keys, it would give away too much
	static String ending(String key) {
		return key.length() > 8 ? key.substring(key.length() - 4) : null;
	}

	private static boolean visible(String text) {
		return text.chars().allMatch(c -> c > ' ' && c < 127);
	}

	private static String address(String baseUrl) {
		String address = ModelSettings.address(baseUrl);
		if (!looksLikeAddress(address)) {
			throw ApiException.badRequest("Enter the server's address, for example https://logos.aet.cit.tum.de/v1.");
		}
		return address;
	}

	private static String newKey(String key) {
		String k = key == null ? "" : key.strip();
		if (k.isEmpty()) {
			return null;
		}
		if (!looksLikeKey(k)) {
			throw ApiException.badRequest(
					"This doesn't look like a key. Paste only the key, without spaces or line breaks.");
		}
		return k;
	}

	private Connection connection(String address, String model, String newKey) {
		return new Connection(address, model, newKey != null ? newKey : settings.keyFor(address).orElse(null));
	}

	private record Answer(boolean ok, String problem, String message, List<String> models) {
	}

	private Answer ask(Connection server) {
		Answer answer;
		try {
			JsonNode a = bridge.checkModel(server);
			answer = new Answer(Nodes.flag(a, "ok"), Nodes.text(a, "problem", ""), Nodes.text(a, "message", ""),
					Nodes.texts(a, "models"));
		}
		catch (BridgeException e) {
			answer = new Answer(false, "bridge", "The model could not be asked: " + e.getMessage(), List.of());
		}
		if ("key".equals(answer.problem()) && server.key() == null) {
			return new Answer(false, "key", ModelSettings.host(server.baseUrl()) + " needs a key. Paste it first.",
					answer.models());
		}
		return answer;
	}

	private ModelStatus status(Connection inUse, Answer answer) {
		String source = settings.keySource(inUse.baseUrl());
		Optional<ModelKeys.Saved> saved = "app".equals(source) ? keys.savedFor(inUse.baseUrl()) : Optional.empty();
		return new ModelStatus(inUse.model(), ModelSettings.host(inUse.baseUrl()), inUse.baseUrl(),
				settings.chosenInApp() ? "app" : "server", source, saved.map(s -> ending(s.key())).orElse(null),
				saved.map(ModelKeys.Saved::savedAt).orElse(null), answer.ok(), answer.ok() ? null : answer.message(),
				answer.models(), servers);
	}
}
