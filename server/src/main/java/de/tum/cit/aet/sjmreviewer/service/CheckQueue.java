package de.tum.cit.aet.sjmreviewer.service;

import de.tum.cit.aet.sjmreviewer.bridge.PythonBridge;
import de.tum.cit.aet.sjmreviewer.config.AppProperties;
import de.tum.cit.aet.sjmreviewer.domain.MapCheck;
import de.tum.cit.aet.sjmreviewer.domain.MapVersion;
import de.tum.cit.aet.sjmreviewer.repository.MapCheckRepository;
import de.tum.cit.aet.sjmreviewer.repository.MapVersionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import jakarta.annotation.PreDestroy;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Component
public class CheckQueue {

	static final int MAX_ATTEMPTS = 3;

	private static final Logger log = LoggerFactory.getLogger(CheckQueue.class);

	private final MapCheckRepository checks;

	private final MapVersionRepository versions;

	private final PythonBridge bridge;

	private final ObjectMapper json;

	private final Path dataDir;

	private final int maxParallel;

	private final Duration retryDelay;

	private final Set<Long> inflight = ConcurrentHashMap.newKeySet();

	private final Map<Long, Instant> notBefore = new ConcurrentHashMap<>();

	private final ExecutorService pool;

	public CheckQueue(MapCheckRepository checks, MapVersionRepository versions, PythonBridge bridge, ObjectMapper json,
			AppProperties props) {
		this.checks = checks;
		this.versions = versions;
		this.bridge = bridge;
		this.json = json;
		this.dataDir = props.dataDir();
		this.maxParallel = Math.max(1, props.maxParallel());
		this.retryDelay = Duration.ofSeconds(props.retrySeconds());
		this.pool = Executors.newFixedThreadPool(this.maxParallel);
	}

	public void add(MapVersion version, boolean start) {
		List<MapCheck> existing = checks.findByVersionId(version.getId());
		for (String criterion : Criteria.ALL) {
			if (existing.stream().noneMatch(c -> c.getCriterion().equals(criterion))) {
				checks.save(new MapCheck(version.getId(), criterion, start ? MapCheck.QUEUED : MapCheck.HELD));
			}
		}
	}

	public int restart(Long versionId) {
		int count = 0;
		for (MapCheck c : checks.findByVersionId(versionId)) {
			if (MapCheck.FAILED.equals(c.getStatus()) || MapCheck.HELD.equals(c.getStatus())) {
				requeue(c);
				count++;
			}
		}
		return count;
	}

	public int restartFailed() {
		List<MapCheck> failed = checks.findByStatusOrderByIdAsc(MapCheck.FAILED);
		failed.forEach(this::requeue);
		return failed.size();
	}

	private void requeue(MapCheck c) {
		c.setStatus(MapCheck.QUEUED);
		c.setAttempts(0);
		c.setError(null);
		c.setFinishedAt(null);
		checks.save(c);
		notBefore.remove(c.getId());
	}

	@Scheduled(fixedDelayString = "${app.poll-millis:2000}")
	public void poll() {
		for (MapCheck c : checks.findByStatusOrderByIdAsc(MapCheck.RUNNING)) {
			if (!inflight.contains(c.getId()) && checks.moveStatus(c.getId(), MapCheck.RUNNING, MapCheck.QUEUED,
					Math.max(0, c.getAttempts() - 1)) > 0) {
				log.info("Check {} was running without a worker; it is queued again", c.getId());
			}
		}
		int free = maxParallel - inflight.size();
		if (free <= 0) {
			return;
		}
		Instant now = Instant.now();
		for (MapCheck c : checks.findByStatusOrderByIdAsc(MapCheck.QUEUED)) {
			if (free <= 0) {
				break;
			}
			Instant wait = notBefore.get(c.getId());
			if (inflight.contains(c.getId()) || (wait != null && wait.isAfter(now))) {
				continue;
			}
			notBefore.remove(c.getId());
			c.setStatus(MapCheck.RUNNING);
			c.setAttempts(c.getAttempts() + 1);
			checks.save(c);
			Long id = c.getId();
			inflight.add(id);
			pool.submit(() -> run(id));
			free--;
		}
	}

	private void run(Long id) {
		try {
			Optional<MapCheck> found = checks.findById(id);
			if (found.isEmpty()) {
				return;
			}
			MapCheck check = found.get();
			Optional<MapVersion> version = versions.findById(check.getVersionId());
			long start = System.currentTimeMillis();
			JsonNode result = null;
			String error = null;
			boolean rateLimited = false;
			try {
				if (version.isEmpty()) {
					throw new IllegalStateException("map version " + check.getVersionId() + " not found");
				}
				result = bridge.check(dataDir.resolve(version.get().getStoredPath()), check.getCriterion());
			}
			catch (Exception e) {
				error = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
				rateLimited = e instanceof PythonBridge.BridgeException b && "rate_limit".equals(b.getKind());
				log.warn("Check {} ({}) attempt {} failed: {}", id, check.getCriterion(), check.getAttempts(), error);
			}
			// server is shutting down, the next start queues the check again
			if (Thread.currentThread().isInterrupted()) {
				return;
			}
			// the map may have been deleted while the model was working
			Optional<MapCheck> current = checks.findById(id);
			if (current.isEmpty()) {
				return;
			}
			MapCheck c = current.get();
			c.setSeconds((System.currentTimeMillis() - start) / 1000.0);
			if (result != null) {
				c.setResultJson(json.writeValueAsString(result));
				c.setModel(clip(Nodes.text(result, "model", ""), 200));
				c.setPromptVersion(clip(Nodes.text(result, "prompt_version", ""), 50));
				c.setStatus(MapCheck.DONE);
				c.setError(null);
				c.setFinishedAt(Instant.now());
			}
			else if (rateLimited) {
				waitForRateLimit(c, error);
			}
			else {
				fail(c, error == null ? "The check gave no answer." : error);
			}
			checks.save(c);
		}
		catch (Exception e) {
			log.error("Check {} could not be saved: {}", id, e.getMessage());
			failWithoutResult(id);
		}
		finally {
			inflight.remove(id);
		}
	}

	private void fail(MapCheck c, String message) {
		c.setError(clip(message, 2000));
		boolean again = c.getAttempts() < MAX_ATTEMPTS;
		c.setStatus(again ? MapCheck.QUEUED : MapCheck.FAILED);
		c.setFinishedAt(again ? null : Instant.now());
		if (again) {
			notBefore.put(c.getId(), Instant.now().plus(retryDelay.multipliedBy(c.getAttempts())));
		}
	}

	private void waitForRateLimit(MapCheck c, String message) {
		c.setError(clip(message, 2000));
		c.setAttempts(Math.max(0, c.getAttempts() - 1));
		c.setStatus(MapCheck.QUEUED);
		c.setFinishedAt(null);
		notBefore.put(c.getId(), Instant.now().plus(retryDelay));
	}

	private void failWithoutResult(Long id) {
		if (Thread.currentThread().isInterrupted()) {
			return;
		}
		try {
			checks.findById(id).ifPresent(c -> {
				fail(c, "The result of the check could not be saved.");
				checks.save(c);
			});
		}
		catch (Exception e) {
			log.warn("Check {} stays running until the database answers again: {}", id, e.getMessage());
		}
	}

	static String clip(String text, int max) {
		// PostgreSQL doesn't accept NUL characters
		String clean = text == null ? "" : text.replace("\0", "");
		if (clean.length() <= max) {
			return clean;
		}
		return clean.substring(0, Character.isHighSurrogate(clean.charAt(max - 1)) ? max - 1 : max);
	}

	@PreDestroy
	public void stop() {
		pool.shutdownNow();
		try {
			if (!pool.awaitTermination(20, TimeUnit.SECONDS)) {
				log.warn("Some checks did not stop in time");
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
