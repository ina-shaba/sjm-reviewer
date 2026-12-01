package de.tum.cit.aet.sjmreviewer.service;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.sjmreviewer.domain.MapCheck;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.MapStatus;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

class MapServiceStatusTest {

	private static List<MapCheck> checks(String... statuses) {
		List<MapCheck> out = new ArrayList<>();
		for (int i = 0; i < statuses.length; i++) {
			out.add(new MapCheck(1L, Criteria.ALL.get(i), statuses[i]));
		}
		return out;
	}

	@Test
	void allQueuedIsWaiting() {
		MapStatus s = MapService.status(checks("queued", "queued", "queued", "queued"), List.of());
		assertThat(s.kind()).isEqualTo("waiting");
		assertThat(s.done()).isZero();
	}

	@Test
	void runningOrPartlyDoneIsChecking() {
		assertThat(MapService.status(checks("running", "queued", "queued", "queued"), List.of()).kind()).isEqualTo("checking");
		MapStatus partly = MapService.status(checks("done", "done", "queued", "queued"), List.of());
		assertThat(partly.kind()).isEqualTo("checking");
		assertThat(partly.done()).isEqualTo(2);
	}

	@Test
	void allDoneIsChecked() {
		MapStatus s = MapService.status(checks("done", "done", "done", "done"), List.of());
		assertThat(s.kind()).isEqualTo("checked");
		assertThat(s.done()).isEqualTo(4);
	}

	@Test
	void heldIsAProblemWithTheReason() {
		MapStatus s = MapService.status(checks("held", "held", "held", "held"), List.of("No Social Impact row found."));
		assertThat(s.kind()).isEqualTo("problem");
		assertThat(s.message()).isEqualTo("No Social Impact row found.");
		assertThat(MapService.status(checks("held", "held", "held", "held"), List.of()).message()).isEqualTo("Not checked yet.");
	}

	@Test
	void failedOnlyOnceNothingRunsAnyMore() {
		assertThat(MapService.status(checks("failed", "done", "running", "queued"), List.of()).kind()).isEqualTo("checking");
		MapStatus s = MapService.status(checks("failed", "done", "done", "done"), List.of());
		assertThat(s.kind()).isEqualTo("failed");
		assertThat(s.done()).isEqualTo(3);
	}

	@Test
	void noChecksAtAllIsWaiting() {
		assertThat(MapService.status(List.of(), List.of()).kind()).isEqualTo("waiting");
	}
}
