package de.tum.cit.aet.sjmreviewer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tum.cit.aet.sjmreviewer.web.ApiException;
import org.junit.jupiter.api.Test;

class ImportNamesTest {

	@Test
	void fileNamesLoseFoldersAndControlCharacters() {
		assertThat(ImportService.cleanName("../../etc/passwd")).isEqualTo("passwd");
		assertThat(ImportService.cleanName("C:\\Users\\reviewer\\Team A.csv")).isEqualTo("Team A.csv");
		assertThat(ImportService.cleanName("Team\u0000 B.csv")).isEqualTo("Team B.csv");
		assertThat(ImportService.cleanName(null)).isEqualTo("map");
		assertThat(ImportService.cleanName("   ")).isEqualTo("map");
		assertThat(ImportService.cleanName("x".repeat(300) + ".csv")).hasSize(200).endsWith(".csv");
	}

	@Test
	void extensionsAndStems() {
		assertThat(ImportService.extension("Map.CSV")).isEqualTo("csv");
		assertThat(ImportService.extension("map.xlsx")).isEqualTo("xlsx");
		assertThat(ImportService.extension("map")).isEmpty();
		assertThat(ImportService.stem("ShareCart.csv")).isEqualTo("ShareCart");
		assertThat(ImportService.stem(".csv")).isEqualTo(".csv");
		assertThat(ImportService.stem("map")).isEqualTo("map");
	}

	@Test
	void sourcesAreOneLineAndUnsortedWhenEmpty() {
		assertThat(ImportService.source(null)).isEqualTo("Unsorted");
		assertThat(ImportService.source("  ")).isEqualTo("Unsorted");
		assertThat(ImportService.source(" WiSe 26/27\n Design ")).isEqualTo("WiSe 26/27 Design");
		assertThat(ImportService.source("WiSe\u0000 26/27")).isEqualTo("WiSe 26/27");
		assertThatThrownBy(() -> ImportService.source("x".repeat(201))).isInstanceOf(ApiException.class);
	}

	@Test
	void teamNamesAreOneLineWithoutControlCharacters() {
		ImportService.PendingFile file = new ImportService.PendingFile("f1", "ShareCart.csv", "csv", null, null, null,
				null);
		assertThat(ImportService.team(file, " Team\u0000 A\n")).isEqualTo("Team A");
		assertThat(ImportService.team(file, "x".repeat(250))).hasSize(200);
	}
}
