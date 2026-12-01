package de.tum.cit.aet.sjmreviewer.service;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.sjmreviewer.bridge.ModelSettings;
import org.junit.jupiter.api.Test;

class ModelKeyRulesTest {

	@Test
	void aKeyHasNoSpacesAndOnlyItsEndIsShown() {
		assertThat(ModelService.looksLikeKey("sk-abc_123.DEF")).isTrue();
		assertThat(ModelService.looksLikeKey("two words")).isFalse();
		assertThat(ModelService.looksLikeKey("line\nbreak")).isFalse();
		assertThat(ModelService.looksLikeKey("schlüssel")).isFalse();
		assertThat(ModelService.looksLikeKey("x".repeat(ModelService.MAX_KEY_LENGTH))).isTrue();
		assertThat(ModelService.looksLikeKey("x".repeat(ModelService.MAX_KEY_LENGTH + 1))).isFalse();
		assertThat(ModelService.ending("sk-test-0000-abcd")).isEqualTo("abcd");
		assertThat(ModelService.ending("short123")).isNull();
	}

	@Test
	void anAddressIsHttpOrHttpsWithAHostAndNoPassword() {
		assertThat(ModelService.looksLikeAddress("https://logos.aet.cit.tum.de/v1")).isTrue();
		assertThat(ModelService.looksLikeAddress("http://host.docker.internal:1234/v1")).isTrue();
		assertThat(ModelService.looksLikeAddress("http://localhost:11434/v1")).isTrue();
		assertThat(ModelService.looksLikeAddress("logos.aet.cit.tum.de")).isFalse();
		assertThat(ModelService.looksLikeAddress("ftp://logos.aet.cit.tum.de/v1")).isFalse();
		assertThat(ModelService.looksLikeAddress("https://name:secret@logos.aet.cit.tum.de/v1")).isFalse();
		assertThat(ModelService.looksLikeAddress("https://logos .aet.cit.tum.de/v1")).isFalse();
		assertThat(ModelService.looksLikeAddress("")).isFalse();
		assertThat(ModelService.looksLikeAddress("https://x.example/" + "v".repeat(ModelService.MAX_ADDRESS_LENGTH)))
				.isFalse();
	}

	@Test
	void addressesAreTheSameServerWhateverTheirCaseAndEndingSlash() {
		assertThat(ModelSettings.address(" https://logos.aet.cit.tum.de/v1/ "))
				.isEqualTo("https://logos.aet.cit.tum.de/v1");
		assertThat(ModelSettings.same("https://Logos.aet.cit.tum.de/v1/", "https://logos.aet.cit.tum.de/v1")).isTrue();
		assertThat(ModelSettings.same("http://localhost:1234/v1", "https://logos.aet.cit.tum.de/v1")).isFalse();
		assertThat(ModelSettings.host("https://logos.aet.cit.tum.de/v1")).isEqualTo("logos.aet.cit.tum.de");
		assertThat(ModelSettings.host("http://localhost:1234/v1")).isEqualTo("localhost:1234");
	}

	@Test
	void aModelIsOneWordAsTheServerListsIt() {
		assertThat(ModelService.looksLikeModel("openai/gpt-oss-120b")).isTrue();
		assertThat(ModelService.looksLikeModel("qwen2.5:7b-instruct")).isTrue();
		assertThat(ModelService.looksLikeModel("")).isFalse();
		assertThat(ModelService.looksLikeModel("gpt oss")).isFalse();
		assertThat(ModelService.looksLikeModel("m".repeat(ModelService.MAX_MODEL_LENGTH + 1))).isFalse();
	}
}
