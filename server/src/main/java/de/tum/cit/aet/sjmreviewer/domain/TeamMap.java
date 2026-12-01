package de.tum.cit.aet.sjmreviewer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "team_map")
public class TeamMap {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 200)
	private String team;

	@Column(nullable = false, length = 200)
	private String source;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt = Instant.now();

	protected TeamMap() {
	}

	public TeamMap(String team, String source) {
		this.team = team;
		this.source = source;
	}

	public Long getId() {
		return id;
	}

	public String getTeam() {
		return team;
	}

	public void setTeam(String team) {
		this.team = team;
	}

	public String getSource() {
		return source;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
