package de.tum.cit.aet.sjmreviewer;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public abstract class IntegrationTestBase {

	static final String POSTGRES = "postgres:" + System.getProperty("postgres.image.tag", "18.6-alpine");

	static final PostgreSQLContainer DB = new PostgreSQLContainer(POSTGRES);

	static final Path FAKE_BRIDGE = Path.of("src", "test", "resources", "fake-bridge").toAbsolutePath();

	protected static void configure(DynamicPropertyRegistry registry) throws IOException {
		configure(registry, 200);
	}

	protected static synchronized void configure(DynamicPropertyRegistry registry, long pollMillis) throws IOException {
		if (!DB.isRunning()) {
			DB.start();
		}
		Path data = Files.createTempDirectory("sjm-reviewer-test");
		registry.add("spring.datasource.url", DB::getJdbcUrl);
		registry.add("spring.datasource.username", DB::getUsername);
		registry.add("spring.datasource.password", DB::getPassword);
		registry.add("app.data-dir", data::toString);
		registry.add("app.python", () -> System.getProperty("app.test.python", "python3"));
		registry.add("app.bridge-dir", FAKE_BRIDGE::toString);
		registry.add("app.scoring-dir", FAKE_BRIDGE::toString);
		registry.add("app.max-parallel", () -> "4");
		registry.add("app.retry-seconds", () -> "1");
		registry.add("app.poll-millis", () -> String.valueOf(pollMillis));
		registry.add("LLM_BASE_URL", () -> "https://fake.example/v1");
		registry.add("LLM_MODEL", () -> "fake-model");
		registry.add("LLM_API_KEY", () -> "");
	}
}
