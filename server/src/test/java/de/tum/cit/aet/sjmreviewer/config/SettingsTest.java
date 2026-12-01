package de.tum.cit.aet.sjmreviewer.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

class SettingsTest {

	@Test
	void defaultsFillMissingSettings() {
		AppProperties p = new AppProperties(null, null, null, null, null, 0, 0, 0, false, null, null);
		assertThat(p.dataDir()).isEqualTo(Path.of("data"));
		assertThat(p.python()).isEqualTo("python3");
		assertThat(p.bridgeDir()).isEqualTo(Path.of("..", "bridge"));
		assertThat(p.scoringDir()).isEqualTo(Path.of("..", "scoring"));
		assertThat(p.promptsDir()).isEqualTo("prompts/v8");
		assertThat(p.maxParallel()).isEqualTo(1);
		assertThat(p.checkRepeats()).isEqualTo(1);
		assertThat(p.retrySeconds()).isEqualTo(90);
		assertThat(p.loopbackPublished()).isFalse();
		assertThat(p.logosUrl()).isEqualTo("https://logos.aet.cit.tum.de/v1");
		assertThat(p.lmStudioUrl()).isEqualTo("http://localhost:1234/v1");
	}

	@Test
	void theServerListensOnlyOnThisComputer() {
		assertThat(SecurityConfig.isLoopback("127.0.0.1")).isTrue();
		assertThat(SecurityConfig.isLoopback(" 127.0.0.1 ")).isTrue();
		assertThat(SecurityConfig.isLoopback("::1")).isTrue();
		assertThat(SecurityConfig.isLoopback("[::1]")).isTrue();
		assertThat(SecurityConfig.isLoopback("0.0.0.0")).isFalse();
		assertThat(SecurityConfig.isLoopback("::")).isFalse();
		assertThat(SecurityConfig.isLoopback("192.168.1.20")).isFalse();
		assertThat(SecurityConfig.isLoopback("")).isFalse();
		assertThat(SecurityConfig.isLoopback(null)).isFalse();

		assertThatCode(() -> SecurityConfig.requireLocal("127.0.0.1", false)).doesNotThrowAnyException();
		assertThatThrownBy(() -> SecurityConfig.requireLocal("0.0.0.0", false)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("APP_LOOPBACK_PUBLISHED");
		assertThatThrownBy(() -> SecurityConfig.requireLocal(null, false)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("every address");
		assertThatCode(() -> SecurityConfig.requireLocal("0.0.0.0", true)).doesNotThrowAnyException();
	}
}
