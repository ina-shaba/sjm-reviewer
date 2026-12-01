package de.tum.cit.aet.sjmreviewer.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CheckQueueTextTest {

	@Test
	void textForTheDatabaseHasNoNulAndFits() {
		assertThat(CheckQueue.clip("gpt-oss\u0000-120b", 200)).isEqualTo("gpt-oss-120b");
		assertThat(CheckQueue.clip(null, 50)).isEmpty();
		assertThat(CheckQueue.clip("x".repeat(60), 50)).hasSize(50);
		assertThat(CheckQueue.clip("x".repeat(49) + "\uD83D\uDE00", 50)).isEqualTo("x".repeat(49));
	}
}
