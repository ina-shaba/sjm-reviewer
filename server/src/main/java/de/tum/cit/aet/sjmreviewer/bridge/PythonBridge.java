package de.tum.cit.aet.sjmreviewer.bridge;

import de.tum.cit.aet.sjmreviewer.config.AppProperties;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import jakarta.annotation.PostConstruct;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class PythonBridge {

	private final AppProperties props;

	private final ObjectMapper json;

	private final ModelSettings model;

	public PythonBridge(AppProperties props, ObjectMapper json, ModelSettings model) {
		this.props = props;
		this.json = json;
		this.model = model;
	}

	@PostConstruct
	public void clearLeftovers() {
		Path tmp = props.dataDir().resolve("tmp");
		if (!Files.isDirectory(tmp)) {
			return;
		}
		try (DirectoryStream<Path> files = Files.newDirectoryStream(tmp, "bridge-*.json")) {
			for (Path file : files) {
				Files.deleteIfExists(file);
			}
		}
		catch (IOException e) {
			// removed on the next start
		}
	}

	public JsonNode importMap(Path upload, Path out) {
		return run(List.of("import-map", upload.toAbsolutePath().toString(), "--out", out.toAbsolutePath().toString()),
				null, Duration.ofMinutes(2));
	}

	public JsonNode check(Path map, String criterion) {
		Path runs = map.resolveSibling(map.getFileName().toString().replaceFirst("\\.xlsx$", "") + ".runs");
		return run(List.of("check", map.toAbsolutePath().toString(), "--criterion", criterion, "--prompts",
				props.promptsDir(), "--repeats", String.valueOf(Math.max(1, props.checkRepeats())), "--runs",
				runs.toAbsolutePath().toString()), null, Duration.ofMinutes(45));
	}

	public JsonNode exportXlsx(String rowsJson, Path out) {
		return run(List.of("export-xlsx", "--out", out.toAbsolutePath().toString()), rowsJson, Duration.ofMinutes(2));
	}

	public JsonNode checkModel(ModelSettings.Connection server) {
		return run(List.of("check-model"), null, Duration.ofMinutes(1), server);
	}

	private JsonNode run(List<String> args, String stdin, Duration timeout) {
		return run(args, stdin, timeout, model.inUse());
	}

	private JsonNode run(List<String> args, String stdin, Duration timeout, ModelSettings.Connection server) {
		List<String> command = new ArrayList<>();
		command.add(props.python());
		command.add(props.bridgeDir().resolve("bridge.py").toAbsolutePath().toString());
		command.addAll(args);
		Process process = null;
		Path answerFile = null;
		try {
			Path tmp = props.dataDir().resolve("tmp");
			Files.createDirectories(tmp);
			answerFile = Files.createTempFile(tmp, "bridge-", ".json");
			ProcessBuilder builder = new ProcessBuilder(command).directory(props.bridgeDir().toFile());
			builder.environment().put("SCORING_DIR", props.scoringDir().toAbsolutePath().toString());
			builder.environment().put("PYTHONDONTWRITEBYTECODE", "1");
			builder.environment().put("PYTHONIOENCODING", "utf-8");
			builder.environment().put("LLM_BASE_URL", server.baseUrl());
			builder.environment().put("LLM_MODEL", server.model());
			if (server.key() != null) {
				builder.environment().put("LLM_API_KEY", server.key());
			}
			else {
				builder.environment().remove("LLM_API_KEY");
			}
			builder.redirectOutput(answerFile.toFile());
			builder.redirectError(ProcessBuilder.Redirect.appendTo(props.dataDir().resolve("bridge.log").toFile()));
			process = builder.start();
			try (OutputStream in = process.getOutputStream()) {
				if (stdin != null) {
					in.write(stdin.getBytes(StandardCharsets.UTF_8));
				}
			}
			if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
				process.destroyForcibly();
				throw new BridgeException("model", "The scoring took longer than " + timeout.toMinutes() + " minutes.");
			}
			byte[] bytes = Files.readAllBytes(answerFile);
			if (bytes.length == 0) {
				throw new BridgeException("internal",
						"No answer from the scoring (exit code " + process.exitValue() + "). See bridge.log.");
			}
			JsonNode answer = json.readTree(bytes);
			if (answer.has("error")) {
				throw new BridgeException(text(answer.get("kind"), "internal"), text(answer.get("error"), ""));
			}
			return answer;
		}
		catch (BridgeException e) {
			throw e;
		}
		catch (InterruptedException e) {
			if (process != null) {
				process.destroyForcibly();
			}
			Thread.currentThread().interrupt();
			throw new BridgeException("interrupted", "Interrupted while waiting for the scoring.");
		}
		catch (Exception e) {
			if (process != null) {
				process.destroyForcibly();
			}
			throw new BridgeException("internal", e.getClass().getSimpleName() + ": " + e.getMessage());
		}
		finally {
			if (answerFile != null) {
				try {
					Files.deleteIfExists(answerFile);
				}
				catch (IOException e) {
					// removed on the next start
				}
			}
		}
	}

	public static String text(JsonNode node, String fallback) {
		return node == null || node.isNull() || node.isObject() || node.isArray() ? fallback : node.asString();
	}

	public static class BridgeException extends RuntimeException {

		private static final long serialVersionUID = 1L;

		private final String kind;

		public BridgeException(String kind, String message) {
			super(message);
			this.kind = kind;
		}

		public String getKind() {
			return kind;
		}
	}
}
