package de.tum.cit.aet.sjmreviewer.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class ApiModels {

	private ApiModels() {
	}

	public record ApiError(String message) {
	}

	public record MapStatus(String kind, int done, String message) {
	}

	public record CriterionLevel(String criterion, Integer model, boolean unsure, Integer yours) {
	}

	public record MapSummary(Long id, String team, String source, Long latestVersionId, int versionNumber,
			int versionCount, Instant addedAt, MapStatus status, List<CriterionLevel> levels, boolean reviewed) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record MapRename(String team) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Phase(String col, String name) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record GridRow(int row, String layer, String group, Map<String, String> cells) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Grid(List<Phase> phases, List<GridRow> rows, List<GridRow> users) {
	}

	public record EvidenceItem(String cell, String quote) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Feedback(String shows, String missing, String question) {
	}

	public record CheckResult(int level, List<Integer> runs, boolean unsure, String why, List<EvidenceItem> evidence,
			Feedback feedback, String model, String promptVersion) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Review(Integer level, String note, Feedback feedback, Instant updatedAt) {
	}

	public record CriterionView(String criterion, String status, String error, CheckResult result, Review review) {
	}

	public record VersionInfo(Long id, int number, Instant addedAt, String filename) {
	}

	public record MapDetail(Long id, String team, String source, List<VersionInfo> versions, VersionInfo version,
			List<String> warnings, List<String> problems, Grid grid, List<CriterionView> criteria) {
	}

	public record ExistingMap(Long id, String team) {
	}

	public record ImportFile(String fileId, String filename, String team, int phases, int groups, int layers,
			List<String> warnings, List<String> problems, String error, ExistingMap existingMap, boolean unchanged) {
	}

	public record ImportPreview(String importId, List<ImportFile> files) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record ImportChoice(String fileId, String team, boolean include) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record ImportConfirm(String source, List<ImportChoice> files) {
	}

	public record ImportResult(int added, int newVersions, int unchanged, int skipped) {
	}

	public record ModelStatus(String model, String server, String baseUrl, String chosenIn, String keySource,
			String keyEnding, Instant keySavedAt, boolean connected, String message, List<String> models,
			List<ModelServer> servers) {
	}

	public record ModelServer(String name, String baseUrl, boolean needsKey) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record ModelChoice(String baseUrl, String model, String key) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record ModelServerTry(String baseUrl, String key) {
	}

	public record ModelOffer(String server, boolean connected, String message, List<String> models, String keySource,
			String keyEnding) {
	}
}
