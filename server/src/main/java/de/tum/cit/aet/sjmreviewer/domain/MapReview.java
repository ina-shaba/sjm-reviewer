package de.tum.cit.aet.sjmreviewer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "map_review")
public class MapReview {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "version_id", nullable = false)
	private Long versionId;

	@Column(nullable = false, length = 30)
	private String criterion;

	@Column(name = "level_value")
	private Integer level;

	@Column(nullable = false)
	private String note = "";

	@Column(name = "feedback_json")
	private String feedbackJson;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt = Instant.now();

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt = Instant.now();

	protected MapReview() {
	}

	public MapReview(Long versionId, String criterion) {
		this.versionId = versionId;
		this.criterion = criterion;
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

	public Integer getLevel() {
		return level;
	}

	public void setLevel(Integer level) {
		this.level = level;
	}

	public String getNote() {
		return note;
	}

	public void setNote(String note) {
		this.note = note;
	}

	public String getFeedbackJson() {
		return feedbackJson;
	}

	public void setFeedbackJson(String feedbackJson) {
		this.feedbackJson = feedbackJson;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(Instant updatedAt) {
		this.updatedAt = updatedAt;
	}
}
