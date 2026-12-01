package de.tum.cit.aet.sjmreviewer.service;

import java.util.List;

public final class Criteria {

	public static final List<String> ALL = List.of("coverage", "connections", "change_over_time", "trade_offs");

	private Criteria() {
	}

	public static boolean isKnown(String criterion) {
		return ALL.contains(criterion);
	}
}
