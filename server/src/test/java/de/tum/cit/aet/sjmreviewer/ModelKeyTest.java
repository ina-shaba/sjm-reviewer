package de.tum.cit.aet.sjmreviewer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import de.tum.cit.aet.sjmreviewer.bridge.PythonBridge;
import de.tum.cit.aet.sjmreviewer.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ModelKeyTest extends IntegrationTestBase {

	private static final String HEADER = "X-Requested-With";

	private static final String VALUE = "sjm-reviewer";

	private static final String KEY = "sk-test-0000-abcd1234";

	private static final String KEYED = "https://keyed.example/v1";

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws IOException {
		configure(registry);
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private ObjectMapper json;

	@Autowired
	private AppProperties props;

	@Autowired
	private PythonBridge bridge;

	@Test
	void aChoiceIsTriedFirstItsKeyNeverSentBackAndTheChecksUseIt() throws Exception {
		JsonNode before = call(get("/api/model"), 200);
		assertThat(text(before, "model")).isEqualTo("fake-model");
		assertThat(text(before, "server")).isEqualTo("fake.example");
		assertThat(text(before, "baseUrl")).isEqualTo("https://fake.example/v1");
		assertThat(text(before, "chosenIn")).isEqualTo("server");
		assertThat(text(before, "keySource")).isEqualTo("none");
		assertThat(before.get("keyEnding").isNull()).isTrue();
		assertThat(before.get("connected").booleanValue()).isTrue();
		assertThat(texts(before.get("models"))).containsExactly("fake-model", "fake-model-large");
		assertThat(text(before.get("servers").get(0), "name")).isEqualTo("Logos");
		assertThat(text(before.get("servers").get(0), "baseUrl")).isEqualTo("https://logos.aet.cit.tum.de/v1");
		assertThat(before.get("servers").get(0).get("needsKey").booleanValue()).isTrue();
		assertThat(text(before.get("servers").get(1), "name")).isEqualTo("LM Studio");
		assertThat(before.get("servers").get(1).get("needsKey").booleanValue()).isFalse();

		assertThat(text(tryServer("logos", null, 400), "message")).startsWith("Enter the server's address");
		assertThat(text(tryServer("https://name:secret@keyed.example/v1", null, 400), "message"))
				.startsWith("Enter the server's address");
		JsonNode noKey = tryServer(KEYED, null, 200);
		assertThat(noKey.get("connected").booleanValue()).isFalse();
		assertThat(text(noKey, "message")).isEqualTo("keyed.example needs a key. Paste it first.");
		assertThat(text(noKey, "keySource")).isEqualTo("none");
		JsonNode wrong = tryServer(KEYED, "sk-WRONG-9999", 200);
		assertThat(text(wrong, "message")).isEqualTo("keyed.example did not accept the key.");
		assertThat(text(wrong, "keySource")).isEqualTo("new");
		JsonNode offered = tryServer(KEYED + "/", KEY, 200);
		assertThat(offered.get("connected").booleanValue()).isTrue();
		assertThat(texts(offered.get("models"))).containsExactly("fake-model", "fake-model-large");
		assertThat(text(call(get("/api/model"), 200), "baseUrl")).isEqualTo("https://fake.example/v1");

		assertThat(text(choose(KEYED, "fake-model-large", "   ", 400), "message"))
				.isEqualTo("keyed.example needs a key. Paste it first. Nothing was saved.");
		assertThat(text(choose(KEYED, "fake-model-large", "two words", 400), "message"))
				.contains("doesn't look like a key");
		assertThat(text(choose(KEYED, "fake-model-large", "x".repeat(501), 400), "message"))
				.contains("doesn't look like a key");
		assertThat(text(choose(KEYED, "fake-model-large", "sk-WRONG-9999", 400), "message"))
				.isEqualTo("keyed.example did not accept the key. Nothing was saved.");
		assertThat(text(choose(KEYED, "unknown-model", KEY, 400), "message"))
				.isEqualTo("keyed.example does not offer unknown-model. Nothing was saved.");
		assertThat(text(choose(KEYED, " ", KEY, 400), "message")).isEqualTo("Choose a model first.");
		assertThat(text(call(get("/api/model"), 200), "chosenIn")).isEqualTo("server");

		String source = "Test model settings";
		MockMultipartFile upload = new MockMultipartFile("files", "kappa.csv", "text/csv",
				"Team,Kappa\nFAILCHECK\n".getBytes(StandardCharsets.UTF_8));
		JsonNode preview = call(multipart("/api/imports").file(upload).param("source", source), 200);
		Map<String, Object> include = Map.of("fileId", text(preview.get("files").get(0), "fileId"), "team", "Kappa",
				"include", true);
		call(post("/api/imports/" + text(preview, "importId")).contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(Map.of("source", source, "files", List.of(include)))), 200);
		waitFor(source, "failed");

		MockHttpServletResponse saved = mvc.perform(put("/api/model").header(HEADER, VALUE)
				.contentType(MediaType.APPLICATION_JSON).content("{\"baseUrl\": \" " + KEYED + "/ \", \"model\": "
						+ "\"fake-model-large\", \"key\": \"  " + KEY + "\\n\"}"))
				.andReturn().getResponse();
		String body = saved.getContentAsString(StandardCharsets.UTF_8);
		assertThat(saved.getStatus()).as(body).isEqualTo(200);
		assertThat(body).doesNotContain(KEY);
		JsonNode status = json.readTree(body);
		assertThat(text(status, "model")).isEqualTo("fake-model-large");
		assertThat(text(status, "server")).isEqualTo("keyed.example");
		assertThat(text(status, "baseUrl")).isEqualTo(KEYED);
		assertThat(text(status, "chosenIn")).isEqualTo("app");
		assertThat(text(status, "keySource")).isEqualTo("app");
		assertThat(text(status, "keyEnding")).isEqualTo("1234");
		assertThat(status.get("keySavedAt").isNull()).isFalse();
		assertThat(status.get("connected").booleanValue()).isTrue();
		assertThat(text(call(get("/api/maps").param("source", source), 200).get(0).get("status"), "kind"))
				.isIn("waiting", "checking");

		Path keys = props.dataDir().resolve("model-keys.json");
		assertThat(Files.readString(keys)).contains(KEY);
		assertThat(Files.readString(props.dataDir().resolve("model.json"))).contains("fake-model-large")
				.doesNotContain(KEY);
		if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
			assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(keys))).isEqualTo("rw-------");
		}
		Path map = Files.writeString(props.dataDir().resolve("key-test.xlsx"), "fake map\n");
		JsonNode checked = bridge.check(map, "coverage");
		assertThat(PythonBridge.text(checked.get("why"), "")).endsWith("Key …1234.");
		assertThat(PythonBridge.text(checked.get("model"), "")).isEqualTo("fake-model-large");

		JsonNode other = choose("https://fake.example/v1", "fake-model", null, 200);
		assertThat(text(other, "keySource")).isEqualTo("none");
		assertThat(PythonBridge.text(bridge.check(map, "coverage").get("why"), ""))
				.isEqualTo("Fake reason for coverage.");
		JsonNode again = tryServer(KEYED, null, 200);
		assertThat(again.get("connected").booleanValue()).isTrue();
		assertThat(text(again, "keySource")).isEqualTo("app");
		assertThat(text(again, "keyEnding")).isEqualTo("1234");
		assertThat(text(choose(KEYED, "fake-model", null, 200), "keySource")).isEqualTo("app");

		JsonNode offline = choose("https://offline.example/v1", "fake-model", null, 200);
		assertThat(offline.get("connected").booleanValue()).isFalse();
		assertThat(text(offline, "message")).isEqualTo("offline.example cannot be reached.");
		assertThat(text(offline, "chosenIn")).isEqualTo("app");

		choose(KEYED, "fake-model", null, 200);
		JsonNode deleted = call(delete("/api/model/key"), 200);
		assertThat(text(deleted, "keySource")).isEqualTo("none");
		assertThat(deleted.get("keyEnding").isNull()).isTrue();
		assertThat(text(deleted, "message")).isEqualTo("keyed.example needs a key. Paste it first.");
		assertThat(Files.readString(keys)).doesNotContain(KEY);
	}

	@Test
	void changingTheModelNeedsTheAppHeader() throws Exception {
		String choice = "{\"baseUrl\": \"" + KEYED + "\", \"model\": \"fake-model\", \"key\": \"" + KEY + "\"}";
		assertThat(mvc.perform(put("/api/model").contentType(MediaType.APPLICATION_JSON).content(choice)).andReturn()
				.getResponse().getStatus()).isEqualTo(403);
		assertThat(mvc.perform(post("/api/model/try").contentType(MediaType.APPLICATION_JSON).content(choice))
				.andReturn().getResponse().getStatus()).isEqualTo(403);
		assertThat(mvc.perform(delete("/api/model/key")).andReturn().getResponse().getStatus()).isEqualTo(403);
		call(put("/api/model").contentType(MediaType.APPLICATION_JSON).content("{not json"), 400);
	}

	private JsonNode tryServer(String baseUrl, String key, int status) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("baseUrl", baseUrl);
		body.put("key", key);
		return call(post("/api/model/try").contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(body)), status);
	}

	private JsonNode choose(String baseUrl, String model, String key, int status) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("baseUrl", baseUrl);
		body.put("model", model);
		body.put("key", key);
		return call(put("/api/model").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)),
				status);
	}

	private void waitFor(String source, String kind) throws Exception {
		long end = System.currentTimeMillis() + 60_000;
		JsonNode maps = null;
		while (System.currentTimeMillis() < end) {
			maps = call(get("/api/maps").param("source", source), 200);
			if (maps.size() == 1 && kind.equals(text(maps.get(0).get("status"), "kind"))) {
				return;
			}
			Thread.sleep(200);
		}
		throw new AssertionError("The map did not get the status " + kind + ": " + maps);
	}

	private JsonNode call(MockHttpServletRequestBuilder request, int status) throws Exception {
		request.header(HEADER, VALUE);
		return answer(mvc.perform(request).andReturn().getResponse(), status);
	}

	private JsonNode call(MockMultipartHttpServletRequestBuilder request, int status) throws Exception {
		request.header(HEADER, VALUE);
		return answer(mvc.perform(request).andReturn().getResponse(), status);
	}

	private JsonNode answer(MockHttpServletResponse response, int status) throws Exception {
		String body = response.getContentAsString(StandardCharsets.UTF_8);
		assertThat(response.getStatus()).as(body).isEqualTo(status);
		return body.isEmpty() ? null : json.readTree(body);
	}

	private static String text(JsonNode node, String field) {
		JsonNode value = node.get(field);
		assertThat(value).as(field + " in " + node).isNotNull();
		return value.isNull() ? null : value.asString();
	}

	private static List<String> texts(JsonNode array) {
		assertThat(array.isArray()).as(String.valueOf(array)).isTrue();
		List<String> out = new ArrayList<>();
		for (int i = 0; i < array.size(); i++) {
			out.add(array.get(i).asString());
		}
		return out;
	}
}
