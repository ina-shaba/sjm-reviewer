package de.tum.cit.aet.sjmreviewer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "map_check")
public class MapCheck {

	public static final String QUEUED = "queued";
	public static final String RUNNING = "running";
	public static final String DONE = "done";
	public static final String FAILED = "failed";
	public static final String HELD = "held";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "version_id", nullable = false)
	private Long versionId;

	@Column(nullable = false, length = 30)
	private String criterion;

	@Column(nullable = false, length = 20)
	private String status;

	@Column(nullable = false)
	private int attempts;

	@Column
	private String error;

	@Column(name = "result_json")
	private String resultJson;

	@Column(length = 200)
	private String model;

	@Column(name = "prompt_version", length = 50)
	private String promptVersion;

	@Column
	private Double seconds;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt = Instant.now();

	@Column(name = "finished_at")
	private Instant finishedAt;

	protected MapCheck() {
	}

	public MapCheck(Long versionId, String criterion, String status) {
		this.versionId = versionId;
		this.criterion = criterion;
		this.status = status;
	}

	public Long getId() {
		return id;
	}

	public Long getVersionId() {
		return versionId;
	}

	public String getCriterion() {
		return criterion;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public int getAttempts() {
		return attempts;
	}

	public void setAttempts(int attempts) {
		this.attempts = attempts;
	}

	public String getError() {
		return error;
	}

	public void setError(String error) {
		this.error = error;
	}

	public String getResultJson() {
		return resultJson;
	}

	public void setResultJson(String resultJson) {
		this.resultJson = resultJson;
	}

	public String getModel() {
		return model;
	}

	public void setModel(String model) {
		this.model = model;
	}

	public String getPromptVersion() {
		return promptVersion;
	}

	public void setPromptVersion(String promptVersion) {
		this.promptVersion = promptVersion;
	}

	public Double getSeconds() {
		return seconds;
	}

	public void setSeconds(Double seconds) {
		this.seconds = seconds;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getFinishedAt() {
		return finishedAt;
	}

	public void setFinishedAt(Instant finishedAt) {
		this.finishedAt = finishedAt;
	}
}
