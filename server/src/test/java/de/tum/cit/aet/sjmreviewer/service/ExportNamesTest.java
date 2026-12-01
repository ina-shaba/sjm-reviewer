package de.tum.cit.aet.sjmreviewer.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ExportNamesTest {

	@Test
	void fileNames() {
		assertThat(ExportService.filename(null)).matches("sjm-scores-all-\\d{4}-\\d{2}-\\d{2}\\.xlsx");
		assertThat(ExportService.filename("WiSe 26/27 Design Thinking"))
				.matches("sjm-scores-wise-26-27-design-thinking-\\d{4}-\\d{2}-\\d{2}\\.xlsx");
		assertThat(ExportService.filename("Ökologie")).matches("sjm-scores-kologie-\\d{4}-\\d{2}-\\d{2}\\.xlsx");
		assertThat(ExportService.filename("???")).matches("sjm-scores-source-\\d{4}-\\d{2}-\\d{2}\\.xlsx");
	}
}
