package de.tum.cit.aet.sjmreviewer.service;

import de.tum.cit.aet.sjmreviewer.config.AppProperties;
import de.tum.cit.aet.sjmreviewer.domain.MapCheck;
import de.tum.cit.aet.sjmreviewer.domain.MapReview;
import de.tum.cit.aet.sjmreviewer.domain.MapVersion;
import de.tum.cit.aet.sjmreviewer.domain.TeamMap;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.CheckResult;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.CriterionLevel;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.CriterionView;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.EvidenceItem;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.Feedback;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.Grid;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.MapDetail;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.MapStatus;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.MapSummary;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.Review;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.VersionInfo;
import de.tum.cit.aet.sjmreviewer.repository.MapCheckRepository;
import de.tum.cit.aet.sjmreviewer.repository.MapReviewRepository;
import de.tum.cit.aet.sjmreviewer.repository.MapVersionRepository;
import de.tum.cit.aet.sjmreviewer.repository.TeamMapRepository;
import de.tum.cit.aet.sjmreviewer.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

@Service
public class MapService {

	private static final Logger log = LoggerFactory.getLogger(MapService.class);

	private final TeamMapRepository maps;

	private final MapVersionRepository versions;

	private final MapCheckRepository checks;

	private final MapReviewRepository reviews;

	private final CheckQueue queue;

	private final ObjectMapper json;

	private final AppProperties props;

	public MapService(TeamMapRepository maps, MapVersionRepository versions, MapCheckRepository checks,
			MapReviewRepository reviews, CheckQueue queue, ObjectMapper json, AppProperties props) {
		this.maps = maps;
		this.versions = versions;
		this.checks = checks;
		this.reviews = reviews;
		this.queue = queue;
		this.json = json;
		this.props = props;
	}

	public List<String> sources() {
		return maps.findSources();
	}

	public List<MapSummary> list(String source) {
		List<TeamMap> all = source == null || source.isBlank() ? maps.findAllByOrderByCreatedAtDescIdDesc()
				: maps.findBySourceOrderByCreatedAtDescIdDesc(source);
		if (all.isEmpty()) {
			return List.of();
		}
		Map<Long, List<MapVersion>> byMap = new HashMap<>();
		for (MapVersion v : versions.findByMapIdIn(all.stream().map(TeamMap::getId).toList())) {
			byMap.computeIfAbsent(v.getMapId(), k -> new ArrayList<>()).add(v);
		}
		Map<Long, MapVersion> latest = new HashMap<>();
		byMap.forEach((mapId, vs) -> latest.put(mapId, vs.stream().max(Comparator.comparingInt(MapVersion::getNumber)).get()));
		List<Long> latestIds = latest.values().stream().map(MapVersion::getId).toList();
		if (latestIds.isEmpty()) {
			return List.of();
		}
		Map<Long, List<MapCheck>> checksBy = group(checks.findByVersionIdIn(latestIds), MapCheck::getVersionId);
		Map<Long, List<MapReview>> reviewsBy = group(reviews.findByVersionIdIn(latestIds), MapReview::getVersionId);

		List<MapSummary> out = new ArrayList<>();
		for (TeamMap m : all) {
			MapVersion v = latest.get(m.getId());
			if (v == null) {
				continue;
			}
			List<MapCheck> vChecks = checksBy.getOrDefault(v.getId(), List.of());
			Map<String, MapReview> vReviews = byCriterion(reviewsBy.getOrDefault(v.getId(), List.of()));
			List<CriterionLevel> levels = new ArrayList<>();
			for (String criterion : Criteria.ALL) {
				MapCheck c = find(vChecks, criterion);
				JsonNode r = result(c);
				MapReview review = vReviews.get(criterion);
				levels.add(new CriterionLevel(criterion, r == null ? null : Nodes.number(r, "score", 0),
						Nodes.runsDiffer(r), review == null ? null : review.getLevel()));
			}
			boolean reviewed = levels.stream().allMatch(l -> l.yours() != null);
			out.add(new MapSummary(m.getId(), m.getTeam(), m.getSource(), v.getId(), v.getNumber(),
					byMap.get(m.getId()).size(), v.getCreatedAt(), status(vChecks, problems(v)), levels, reviewed));
		}
		return out;
	}

	public MapDetail get(Long mapId, Long versionId) {
		TeamMap m = maps.findById(mapId).orElseThrow(() -> ApiException.notFound("This map doesn't exist (any more)."));
		List<MapVersion> vs = versions.findByMapIdOrderByNumberAsc(mapId);
		if (vs.isEmpty()) {
			throw ApiException.notFound("This map has no versions.");
		}
		MapVersion v = versionId == null ? vs.get(vs.size() - 1)
				: vs.stream().filter(x -> x.getId().equals(versionId)).findFirst()
						.orElseThrow(() -> ApiException.notFound("This version doesn't belong to the map."));
		List<MapCheck> vChecks = checks.findByVersionId(v.getId());
		Map<String, MapReview> vReviews = byCriterion(reviews.findByVersionId(v.getId()));
		List<CriterionView> criteria = new ArrayList<>();
		for (String criterion : Criteria.ALL) {
			MapCheck c = find(vChecks, criterion);
			criteria.add(new CriterionView(criterion, c == null ? MapCheck.HELD : c.getStatus(),
					c == null ? null : c.getError(), checkResult(result(c)), review(vReviews.get(criterion))));
		}
		JsonNode info = json.readTree(v.getInfoJson());
		Grid grid = json.readValue(v.getGridJson(), Grid.class);
		return new MapDetail(m.getId(), m.getTeam(), m.getSource(), vs.stream().map(MapService::info).toList(), info(v),
				Nodes.texts(info, "warnings"), Nodes.texts(info, "problems"), grid, criteria);
	}

	public void delete(Long mapId) {
		TeamMap m = maps.findById(mapId).orElseThrow(() -> ApiException.notFound("This map doesn't exist (any more)."));
		maps.delete(m);
		Path dir = props.dataDir().resolve("maps").resolve(String.valueOf(mapId));
		if (Files.isDirectory(dir)) {
			try (Stream<Path> files = Files.walk(dir)) {
				files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
			}
			catch (IOException e) {
				log.warn("Files of map {} could not be deleted: {}", mapId, e.getMessage());
			}
		}
	}

	public void rename(Long mapId, String name) {
		TeamMap m = maps.findById(mapId).orElseThrow(() -> ApiException.notFound("This map doesn't exist (any more)."));
		String team = ImportService.oneLine(name);
		if (team.isEmpty()) {
			throw ApiException.badRequest("Type a name for the map.");
		}
		if (team.length() > ImportService.MAX_NAME) {
			throw ApiException.badRequest("Keep the name under " + ImportService.MAX_NAME + " characters.");
		}
		boolean taken = maps.findFirstBySourceIgnoreCaseAndTeamIgnoreCaseOrderByIdAsc(m.getSource(), team)
				.filter(other -> !other.getId().equals(mapId)).isPresent();
		if (taken) {
			throw nameTaken(m.getSource());
		}
		m.setTeam(team);
		try {
			maps.saveAndFlush(m);
		}
		catch (DataIntegrityViolationException e) {
			throw nameTaken(m.getSource());
		}
	}

	private static ApiException nameTaken(String source) {
		return ApiException.conflict("Another map from " + source + " already has this name.");
	}

	public void startChecks(Long versionId) {
		if (!versions.existsById(versionId)) {
			throw ApiException.notFound("This version doesn't exist (any more).");
		}
		queue.restart(versionId);
	}

	static MapStatus status(List<MapCheck> vChecks, List<String> problems) {
		long done = vChecks.stream().filter(c -> MapCheck.DONE.equals(c.getStatus())).count();
		boolean held = vChecks.stream().anyMatch(c -> MapCheck.HELD.equals(c.getStatus()));
		boolean busy = vChecks.stream().anyMatch(c -> MapCheck.QUEUED.equals(c.getStatus())
				|| MapCheck.RUNNING.equals(c.getStatus()));
		boolean running = vChecks.stream().anyMatch(c -> MapCheck.RUNNING.equals(c.getStatus()));
		boolean failed = vChecks.stream().anyMatch(c -> MapCheck.FAILED.equals(c.getStatus()));
		if (held && !busy) {
			return new MapStatus("problem", (int) done, problems.isEmpty() ? "Not checked yet." : problems.get(0));
		}
		if (done == Criteria.ALL.size()) {
			return new MapStatus("checked", (int) done, null);
		}
		if (failed && !busy) {
			return new MapStatus("failed", (int) done, "The check failed. Try again.");
		}
		if (running || done > 0) {
			return new MapStatus("checking", (int) done, null);
		}
		return new MapStatus("waiting", (int) done, null);
	}

	List<String> problems(MapVersion v) {
		return Nodes.texts(json.readTree(v.getInfoJson()), "problems");
	}

	JsonNode result(MapCheck c) {
		return c == null || !MapCheck.DONE.equals(c.getStatus()) || c.getResultJson() == null ? null
				: json.readTree(c.getResultJson());
	}

	static CheckResult checkResult(JsonNode r) {
		if (r == null) {
			return null;
		}
		List<Integer> runs = Nodes.items(r, "run_scores").stream().filter(JsonNode::isNumber).map(JsonNode::intValue)
				.toList();
		List<EvidenceItem> evidence = Nodes.items(r, "evidence_items").stream()
				.map(e -> new EvidenceItem(Nodes.text(e, "cell", ""), Nodes.text(e, "quote", "")))
				.filter(e -> !e.cell().isEmpty()).toList();
		Feedback feedback = new Feedback(Nodes.text(r, "shows", ""), Nodes.text(r, "missing", ""),
				Nodes.text(r, "question", ""));
		return new CheckResult(Nodes.number(r, "score", 0), runs, Nodes.runsDiffer(r), Nodes.text(r, "why", ""),
				evidence, feedback, Nodes.text(r, "model", ""), Nodes.text(r, "prompt_version", ""));
	}

	Review review(MapReview r) {
		if (r == null) {
			return new Review(null, "", null, null);
		}
		Feedback feedback = r.getFeedbackJson() == null ? null : json.readValue(r.getFeedbackJson(), Feedback.class);
		return new Review(r.getLevel(), r.getNote(), feedback, r.getUpdatedAt());
	}

	static VersionInfo info(MapVersion v) {
		return new VersionInfo(v.getId(), v.getNumber(), v.getCreatedAt(), v.getFilename());
	}

	static MapCheck find(List<MapCheck> vChecks, String criterion) {
		return vChecks.stream().filter(c -> c.getCriterion().equals(criterion)).findFirst().orElse(null);
	}

	static Map<String, MapReview> byCriterion(List<MapReview> rs) {
		Map<String, MapReview> out = new HashMap<>();
		rs.forEach(r -> out.put(r.getCriterion(), r));
		return out;
	}

	static <T> Map<Long, List<T>> group(List<T> items, Function<T, Long> key) {
		Map<Long, List<T>> out = new HashMap<>();
		for (T item : items) {
			out.computeIfAbsent(key.apply(item), k -> new ArrayList<>()).add(item);
		}
		return out;
	}
}
