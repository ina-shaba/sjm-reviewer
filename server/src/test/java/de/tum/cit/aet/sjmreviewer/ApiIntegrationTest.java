package de.tum.cit.aet.sjmreviewer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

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
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@SpringBootTest(properties = "springdoc.api-docs.enabled=true")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ApiIntegrationTest extends IntegrationTestBase {

	private static final String HEADER = "X-Requested-With";

	private static final String VALUE = "sjm-reviewer";

	private static final List<String> CRITERIA = List.of("coverage", "connections", "change_over_time", "trade_offs");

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

	@Test
	void addCheckReviewExportAndDelete() throws Exception {
		String source = source();
		JsonNode preview = upload(source, csv("alpha.csv", "Team,Alpha\nfirst map\n"),
				csv("beta.csv", "Team,Beta\nNOSOCIAL\n"), csv("broken.csv", "BROKEN"),
				new MockMultipartFile("files", "notes.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8)));
		JsonNode files = preview.get("files");
		assertThat(files.size()).isEqualTo(4);
		assertThat(text(files.get(0), "team")).isEqualTo("Alpha");
		assertThat(files.get(0).get("phases").intValue()).isEqualTo(2);
		assertThat(files.get(0).get("error").isNull()).isTrue();
		assertThat(files.get(1).get("problems").size()).isEqualTo(1);
		assertThat(text(files.get(2), "error")).isEqualTo("No phases row found.");
		assertThat(text(files.get(3), "error")).contains("not a CSV or Excel file");

		Map<String, Object> renamed = confirmBody(source, files, Map.of(text(files.get(0), "fileId"), "Alpha Team"));
		JsonNode again = call(post("/api/imports/" + text(preview, "importId") + "/preview").contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(renamed)), 200);
		assertThat(text(again.get("files").get(0), "team")).isEqualTo("Alpha Team");
		assertThat(list(source).size()).isZero();

		JsonNode result = confirm(preview, confirmBody(source, files, Map.of()));
		assertThat(result.get("added").intValue()).isEqualTo(2);
		assertThat(result.get("skipped").intValue()).isEqualTo(2);
		assertThat(call(get("/api/sources"), 200).toString()).contains(source);

		JsonNode alpha = waitFor(source, "Alpha", "checked");
		assertThat(alpha.get("status").get("done").intValue()).isEqualTo(4);
		JsonNode levels = alpha.get("levels");
		for (int i = 0; i < CRITERIA.size(); i++) {
			assertThat(text(levels.get(i), "criterion")).isEqualTo(CRITERIA.get(i));
			assertThat(levels.get(i).get("model").intValue()).isEqualTo(3 - i);
			assertThat(levels.get(i).get("yours").isNull()).isTrue();
		}
		assertThat(levels.get(3).get("unsure").booleanValue()).isTrue();
		assertThat(alpha.get("reviewed").booleanValue()).isFalse();

		JsonNode beta = waitFor(source, "Beta", "problem");
		assertThat(text(beta.get("status"), "message")).contains("Social Impact");
		JsonNode betaDetail = call(get("/api/maps/" + beta.get("id").longValue()), 200);
		assertThat(betaDetail.get("problems").size()).isEqualTo(1);
		assertThat(betaDetail.get("warnings").size()).isZero();
		assertThat(text(betaDetail.get("criteria").get(0), "status")).isEqualTo("held");

		long alphaId = alpha.get("id").longValue();
		long alphaVersion = alpha.get("latestVersionId").longValue();
		JsonNode detail = call(get("/api/maps/" + alphaId), 200);
		assertThat(text(detail, "team")).isEqualTo("Alpha");
		assertThat(text(detail.get("grid").get("phases").get(0), "name")).isEqualTo("Phase 1");
		assertThat(text(detail.get("grid").get("rows").get(0).get("cells"), "C")).isEqualTo("first step");
		assertThat(text(detail.get("grid").get("users").get(1), "layer")).isEqualTo("User Group 01");
		JsonNode coverage = detail.get("criteria").get(0);
		assertThat(text(coverage, "status")).isEqualTo("done");
		assertThat(coverage.get("result").get("level").intValue()).isEqualTo(3);
		assertThat(coverage.get("result").get("runs").size()).isEqualTo(3);
		assertThat(text(coverage.get("result"), "why")).isEqualTo("Fake reason for coverage.");
		assertThat(text(coverage.get("result").get("evidence").get(0), "cell")).isEqualTo("C3");
		assertThat(text(coverage.get("result").get("feedback"), "question")).isEqualTo("What happens next?");
		assertThat(text(coverage.get("result"), "model")).isEqualTo("fake-model");
		assertThat(coverage.get("review").get("level").isNull()).isTrue();

		for (String criterion : CRITERIA) {
			Map<String, Object> review = new HashMap<>();
			review.put("level", 2);
			review.put("note", criterion.equals("connections") ? "reaches non-users" : "");
			review.put("feedback", criterion.equals("coverage")
					? Map.of("shows", "Edited strength.", "missing", "Edited gap.", "question", "Edited question?")
					: null);
			JsonNode saved = call(put("/api/versions/" + alphaVersion + "/reviews/" + criterion)
					.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(review)), 200);
			assertThat(saved.get("level").intValue()).isEqualTo(2);
			assertThat(saved.get("updatedAt").isNull()).isFalse();
		}
		JsonNode reviewed = find(list(source), "Alpha");
		assertThat(reviewed.get("reviewed").booleanValue()).isTrue();
		JsonNode afterReview = call(get("/api/maps/" + alphaId), 200);
		assertThat(text(afterReview.get("criteria").get(0).get("review").get("feedback"), "shows")).isEqualTo("Edited strength.");
		assertThat(afterReview.get("criteria").get(1).get("review").get("feedback").isNull()).isTrue();
		assertThat(text(afterReview.get("criteria").get(1).get("review"), "note")).isEqualTo("reaches non-users");

		call(post("/api/versions/" + beta.get("latestVersionId").longValue() + "/checks"), 204);
		waitFor(source, "Beta", "checked");

		MockHttpServletResponse export = mvc.perform(get("/api/export").param("source", source)).andReturn().getResponse();
		assertThat(export.getStatus()).isEqualTo(200);
		assertThat(export.getContentType()).isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
		assertThat(export.getHeader("Content-Disposition")).startsWith("attachment").contains(".xlsx");
		JsonNode rows = json.readTree(export.getContentAsByteArray()).get("rows");
		assertThat(rows.size()).isEqualTo(2);
		assertThat(text(rows.get(0), "team")).isEqualTo("Alpha");
		assertThat(text(rows.get(1), "team")).isEqualTo("Beta");
		assertThat(rows.get(0).get("version").intValue()).isEqualTo(1);
		assertThat(rows.get(0).get("criteria").get("connections").get("yours").intValue()).isEqualTo(2);
		assertThat(text(rows.get(0).get("criteria").get("connections"), "note")).isEqualTo("reaches non-users");
		assertThat(rows.get(0).get("criteria").get("coverage").get("model").intValue()).isEqualTo(3);
		assertThat(rows.get(1).get("criteria").get("coverage").get("yours").isNull()).isTrue();

		Path folder = props.dataDir().resolve("maps").resolve(String.valueOf(alphaId));
		assertThat(Files.isDirectory(folder)).isTrue();
		call(delete("/api/maps/" + alphaId), 204);
		call(get("/api/maps/" + alphaId), 404);
		assertThat(Files.exists(folder)).isFalse();
		assertThat(list(source).size()).isEqualTo(1);
	}

	@Test
	void newVersionsAndUnchangedFiles() throws Exception {
		String source = source();
		JsonNode first = upload(source, csv("gamma.csv", "Team,Gamma\nversion one\n"));
		confirm(first, confirmBody(source, first.get("files"), Map.of()));
		JsonNode gamma = waitFor(source, "Gamma", "checked");

		// same file again: recognised, not saved twice
		JsonNode same = upload(source.toUpperCase(), csv("gamma.csv", "Team,Gamma\nversion one\n"));
		JsonNode sameFile = same.get("files").get(0);
		assertThat(sameFile.get("existingMap").get("id").longValue()).isEqualTo(gamma.get("id").longValue());
		assertThat(sameFile.get("unchanged").booleanValue()).isTrue();
		JsonNode sameResult = confirm(same, confirmBody(source.toUpperCase(), same.get("files"), Map.of()));
		assertThat(sameResult.get("unchanged").intValue()).isEqualTo(1);
		assertThat(sameResult.get("added").intValue()).isZero();

		JsonNode changed = upload(source, csv("gamma-v2.csv", "Team,Gamma\nversion two\n"));
		assertThat(changed.get("files").get(0).get("unchanged").booleanValue()).isFalse();
		JsonNode changedResult = confirm(changed, confirmBody(source, changed.get("files"), Map.of()));
		assertThat(changedResult.get("newVersions").intValue()).isEqualTo(1);
		JsonNode updated = waitFor(source, "Gamma", "checked");
		assertThat(updated.get("versionNumber").intValue()).isEqualTo(2);
		assertThat(updated.get("versionCount").intValue()).isEqualTo(2);

		JsonNode detail = call(get("/api/maps/" + updated.get("id").longValue()), 200);
		assertThat(detail.get("versions").size()).isEqualTo(2);
		assertThat(detail.get("version").get("number").intValue()).isEqualTo(2);
		long firstVersion = detail.get("versions").get(0).get("id").longValue();
		JsonNode old = call(get("/api/maps/" + updated.get("id").longValue()).param("versionId", String.valueOf(firstVersion)), 200);
		assertThat(old.get("version").get("number").intValue()).isEqualTo(1);
		assertThat(text(old.get("version"), "filename")).isEqualTo("gamma.csv");
		call(get("/api/maps/" + updated.get("id").longValue()).param("versionId", "999999"), 404);

		JsonNode left = upload(source, csv("delta.csv", "Team,Delta\n"));
		Map<String, Object> body = confirmBody(source, left.get("files"), Map.of());
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> choices = (List<Map<String, Object>>) body.get("files");
		choices.get(0).put("include", false);
		assertThat(confirm(left, body).get("skipped").intValue()).isEqualTo(1);
		JsonNode cancelled = upload(source, csv("epsilon.csv", "Team,Epsilon\n"));
		call(delete("/api/imports/" + text(cancelled, "importId")), 204);
		call(post("/api/imports/" + text(cancelled, "importId")).contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(confirmBody(source, cancelled.get("files"), Map.of()))), 404);
		assertThat(list(source).size()).isEqualTo(1);
	}

	@Test
	void aRenamedMapGetsItsNewVersionsUnderTheNewName() throws Exception {
		String source = source();
		JsonNode preview = upload(source, csv("theta.csv", "Team,Theta\nversion one\n"),
				csv("iota.csv", "Team,Iota\n"));
		confirm(preview, confirmBody(source, preview.get("files"), Map.of()));
		long theta = find(list(source), "Theta").get("id").longValue();

		rename(theta, "{\"team\": \" Theta\\n Two \"}", 204);
		assertThat(text(call(get("/api/maps/" + theta), 200), "team")).isEqualTo("Theta Two");
		rename(theta, "{\"team\": \"THETA TWO\"}", 204);
		assertThat(find(list(source), "THETA TWO")).isNotNull();

		assertThat(text(rename(theta, "{\"team\": \"iota\"}", 409), "message")).contains(source);
		rename(theta, "{\"team\": \"  \"}", 400);
		rename(theta, "{}", 400);
		rename(123456789L, "{\"team\": \"Kappa\"}", 404);
		assertThat(find(list(source), "THETA TWO").get("versionCount").intValue()).isEqualTo(1);

		JsonNode next = upload(source, csv("theta-v2.csv", "Team,Theta Two\nversion two\n"),
				csv("theta-old.csv", "Team,Theta\nversion three\n"));
		assertThat(next.get("files").get(0).get("existingMap").get("id").longValue()).isEqualTo(theta);
		assertThat(next.get("files").get(1).get("existingMap").isNull()).isTrue();
		call(delete("/api/imports/" + text(next, "importId")), 204);
	}

	@Test
	void importsAtTheSameMomentKeepEveryVersionWithItsOwnFiles() throws Exception {
		String source = source();
		List<JsonNode> once = confirmAtOnce(source, upload(source, csv("theta.csv", "Team,Theta\nsame map\n")),
				upload(source, csv("theta.csv", "Team,Theta\nsame map\n")));
		assertThat(once.get(0).get("added").intValue() + once.get(1).get("added").intValue()).isEqualTo(1);
		assertThat(once.get(0).get("unchanged").intValue() + once.get(1).get("unchanged").intValue()).isEqualTo(1);
		JsonNode maps = list(source);
		assertThat(maps.size()).isEqualTo(1);
		long thetaId = maps.get(0).get("id").longValue();

		List<JsonNode> twice = confirmAtOnce(source, upload(source, csv("theta-2.csv", "Team,Theta\nversion two\n")),
				upload(source, csv("theta-3.csv", "Team,Theta\nversion three\n")));
		assertThat(twice.get(0).get("newVersions").intValue() + twice.get(1).get("newVersions").intValue())
				.isEqualTo(2);
		assertThat(call(get("/api/maps/" + thetaId), 200).get("versions").size()).isEqualTo(3);
		try (Stream<Path> files = Files.list(props.dataDir().resolve("maps").resolve(String.valueOf(thetaId)))) {
			assertThat(files.count()).isEqualTo(6);
		}
	}

	@Test
	void failedChecksAreTriedAgainAndCanBeStartedByHand() throws Exception {
		String source = source();
		JsonNode preview = upload(source, csv("zeta.csv", "Team,Zeta\nFAILCHECK\n"));
		confirm(preview, confirmBody(source, preview.get("files"), Map.of()));
		JsonNode zeta = waitFor(source, "Zeta", "failed");
		JsonNode detail = call(get("/api/maps/" + zeta.get("id").longValue()), 200);
		JsonNode coverage = detail.get("criteria").get(0);
		assertThat(text(coverage, "status")).isEqualTo("failed");
		assertThat(text(coverage, "error")).contains("Connection error");
		call(post("/api/versions/" + zeta.get("latestVersionId").longValue() + "/checks"), 204);
		JsonNode restarted = call(get("/api/maps/" + zeta.get("id").longValue()), 200);
		assertThat(text(restarted.get("criteria").get(0), "status")).isIn("queued", "running");
		waitFor(source, "Zeta", "failed");
	}

	@Test
	void checksRefusedForTheRateLimitDoNotUseUpTheirTries() throws Exception {
		String source = source();
		JsonNode preview = upload(source, csv("theta.csv", "Team,Theta\nRATELIMIT\n"));
		confirm(preview, confirmBody(source, preview.get("files"), Map.of()));
		JsonNode theta = waitFor(source, "Theta", "checked");
		assertThat(theta.get("status").get("done").intValue()).isEqualTo(4);
		JsonNode criteria = call(get("/api/maps/" + theta.get("id").longValue()), 200).get("criteria");
		for (int i = 0; i < CRITERIA.size(); i++) {
			assertThat(text(criteria.get(i), "status")).isEqualTo("done");
			assertThat(criteria.get(i).get("error").isNull()).isTrue();
		}
	}

	@Test
	void wrongRequestsGetPlainAnswers() throws Exception {
		// changes without the app's header are refused
		MockHttpServletResponse refused = mvc.perform(multipart("/api/imports")
				.file(csv("alpha.csv", "Team,Alpha\n"))).andReturn().getResponse();
		assertThat(refused.getStatus()).isEqualTo(403);
		assertThat(message(refused)).contains("did not come from the app");
		MockHttpServletResponse encoded = mvc.perform(post(URI.create("/%61pi/versions/123456789/checks"))).andReturn()
				.getResponse();
		assertThat(encoded.getStatus()).isEqualTo(403);
		assertThat(message(encoded)).contains("did not come from the app");
		assertThat(text(call(post(URI.create("/%61pi/versions/123456789/checks")), 404), "message")).contains("version");
		// only requests addressed to localhost get an answer
		MockHttpServletResponse elsewhere = mvc.perform(get("/api/maps").header("Host", "evil.example")).andReturn()
				.getResponse();
		assertThat(elsewhere.getStatus()).isEqualTo(403);

		call(multipart("/api/imports"), 400);
		call(get("/api/maps/123456789"), 404);
		call(get("/api/maps/not-a-number"), 400);
		call(post("/api/versions/123456789/checks"), 404);
		call(post("/api/imports/no-such-import").contentType(MediaType.APPLICATION_JSON).content("{}"), 404);
		call(post("/api/imports/no-such-import").contentType(MediaType.APPLICATION_JSON).content("{not json"), 400);

		String source = source();
		JsonNode preview = upload(source, csv("eta.csv", "Team,Eta\n"));
		confirm(preview, confirmBody(source, preview.get("files"), Map.of()));
		long version = waitFor(source, "Eta", "checked").get("latestVersionId").longValue();
		call(put("/api/versions/" + version + "/reviews/coverage").contentType(MediaType.APPLICATION_JSON)
				.content("{\"level\": 4, \"note\": \"\"}"), 400);
		call(put("/api/versions/" + version + "/reviews/usefulness").contentType(MediaType.APPLICATION_JSON)
				.content("{\"level\": 1, \"note\": \"\"}"), 400);
		call(put("/api/versions/123456789/reviews/coverage").contentType(MediaType.APPLICATION_JSON)
				.content("{\"level\": 1, \"note\": \"\"}"), 404);
		JsonNode cleared = call(put("/api/versions/" + version + "/reviews/coverage").contentType(MediaType.APPLICATION_JSON)
				.content("{\"level\": null, \"note\": \"later\", \"feedback\": null}"), 200);
		assertThat(cleared.get("level").isNull()).isTrue();
	}

	@Test
	void theServerHasExactlyTheOperationsOfTheContract() throws Exception {
		Set<String> contract = new TreeSet<>();
		Pattern pathLine = Pattern.compile("^  (/api/\\S+):\\s*$");
		Pattern methodLine = Pattern.compile("^    (get|post|put|delete|patch):\\s*$");
		Pattern idLine = Pattern.compile("^      operationId:\\s*(\\S+)\\s*$");
		String path = null;
		String method = null;
		for (String line : Files.readAllLines(Path.of("..", "api", "openapi.yaml"))) {
			if (line.startsWith("components:")) {
				break;
			}
			Matcher m;
			if ((m = pathLine.matcher(line)).matches()) {
				path = m.group(1);
			}
			else if ((m = methodLine.matcher(line)).matches()) {
				method = m.group(1);
			}
			else if ((m = idLine.matcher(line)).matches()) {
				contract.add(method.toUpperCase() + " " + path + " " + m.group(1));
			}
		}
		assertThat(contract).hasSize(16);

		MockHttpServletResponse response = mvc.perform(get("/v3/api-docs")).andReturn().getResponse();
		assertThat(response.getStatus()).isEqualTo(200);
		Map<?, ?> docs = json.readValue(response.getContentAsString(StandardCharsets.UTF_8), Map.class);
		Set<String> server = new TreeSet<>();
		for (Map.Entry<?, ?> p : ((Map<?, ?>) docs.get("paths")).entrySet()) {
			if (!String.valueOf(p.getKey()).startsWith("/api/")) {
				continue;
			}
			for (Map.Entry<?, ?> m : ((Map<?, ?>) p.getValue()).entrySet()) {
				Object operationId = ((Map<?, ?>) m.getValue()).get("operationId");
				server.add(String.valueOf(m.getKey()).toUpperCase() + " " + p.getKey() + " " + operationId);
			}
		}
		assertThat(server).isEqualTo(contract);
	}

	private static String source() {
		return "Test " + UUID.randomUUID().toString().substring(0, 8);
	}

	private static MockMultipartFile csv(String name, String content) {
		return new MockMultipartFile("files", name, "text/csv", content.getBytes(StandardCharsets.UTF_8));
	}

	private JsonNode upload(String source, MockMultipartFile... files) throws Exception {
		MockMultipartHttpServletRequestBuilder request = multipart("/api/imports");
		for (MockMultipartFile file : files) {
			request.file(file);
		}
		request.param("source", source);
		return call(request, 200);
	}

	private static Map<String, Object> confirmBody(String source, JsonNode files, Map<String, String> teams) {
		List<Map<String, Object>> choices = new ArrayList<>();
		for (int i = 0; i < files.size(); i++) {
			JsonNode f = files.get(i);
			Map<String, Object> choice = new LinkedHashMap<>();
			choice.put("fileId", text(f, "fileId"));
			choice.put("team", teams.getOrDefault(text(f, "fileId"), f.get("team").isNull() ? "" : text(f, "team")));
			choice.put("include", true);
			choices.add(choice);
		}
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("source", source);
		body.put("files", choices);
		return body;
	}

	private JsonNode confirm(JsonNode preview, Map<String, Object> body) throws Exception {
		return call(post("/api/imports/" + text(preview, "importId")).contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(body)), 200);
	}

	private List<JsonNode> confirmAtOnce(String source, JsonNode... previews) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(previews.length);
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<JsonNode>> answers = new ArrayList<>();
			for (JsonNode preview : previews) {
				answers.add(pool.submit(() -> {
					start.await();
					return confirm(preview, confirmBody(source, preview.get("files"), Map.of()));
				}));
			}
			start.countDown();
			List<JsonNode> results = new ArrayList<>();
			for (Future<JsonNode> answer : answers) {
				results.add(answer.get(60, TimeUnit.SECONDS));
			}
			return results;
		}
		finally {
			pool.shutdownNow();
		}
	}

	private JsonNode list(String source) throws Exception {
		return call(get("/api/maps").param("source", source), 200);
	}

	private JsonNode rename(long mapId, String body, int status) throws Exception {
		return call(patch("/api/maps/" + mapId).contentType(MediaType.APPLICATION_JSON).content(body), status);
	}

	private static JsonNode find(JsonNode maps, String team) {
		for (int i = 0; i < maps.size(); i++) {
			if (team.equals(text(maps.get(i), "team"))) {
				return maps.get(i);
			}
		}
		return null;
	}

	private JsonNode waitFor(String source, String team, String kind) throws Exception {
		long end = System.currentTimeMillis() + 60_000;
		JsonNode map = null;
		while (System.currentTimeMillis() < end) {
			map = find(list(source), team);
			if (map != null && kind.equals(text(map.get("status"), "kind"))) {
				return map;
			}
			Thread.sleep(200);
		}
		throw new AssertionError(team + " did not get the status " + kind + ": " + map);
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
		if (status >= 400) {
			assertThat(text(json.readTree(body), "message")).as(body).isNotBlank();
		}
		return body.isEmpty() ? null : json.readTree(body);
	}

	private String message(MockHttpServletResponse response) throws Exception {
		return text(json.readTree(response.getContentAsString(StandardCharsets.UTF_8)), "message");
	}

	private static String text(JsonNode node, String field) {
		JsonNode value = node.get(field);
		assertThat(value).as(field + " in " + node).isNotNull();
		return value.isNull() ? null : value.asString();
	}
}
