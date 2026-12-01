package de.tum.cit.aet.sjmreviewer.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

@ConfigurationProperties("app")
public record AppProperties(Path dataDir, String python, Path bridgeDir, Path scoringDir, String promptsDir,
		int maxParallel, int checkRepeats, int retrySeconds, boolean loopbackPublished, String logosUrl,
		String lmStudioUrl) {

	public AppProperties {
		dataDir = dataDir == null ? Path.of("data") : dataDir;
		python = python == null || python.isBlank() ? "python3" : python;
		bridgeDir = bridgeDir == null ? Path.of("..", "bridge") : bridgeDir;
		scoringDir = scoringDir == null ? Path.of("..", "scoring") : scoringDir;
		promptsDir = promptsDir == null || promptsDir.isBlank() ? "prompts/v8" : promptsDir;
		maxParallel = Math.max(1, maxParallel);
		checkRepeats = Math.max(1, checkRepeats);
		retrySeconds = retrySeconds <= 0 ? 90 : retrySeconds;
		logosUrl = logosUrl == null || logosUrl.isBlank() ? "https://logos.aet.cit.tum.de/v1" : logosUrl.strip();
		lmStudioUrl = lmStudioUrl == null || lmStudioUrl.isBlank() ? "http://localhost:1234/v1" : lmStudioUrl.strip();
	}
}
