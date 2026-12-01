package de.tum.cit.aet.sjmreviewer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "map_version")
public class MapVersion {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "map_id", nullable = false)
	private Long mapId;

	@Column(name = "version_number", nullable = false)
	private int number;

	@Column(nullable = false, length = 300)
	private String filename;

	@Column(name = "stored_path", nullable = false, length = 1000)
	private String storedPath;

	@Column(name = "content_hash", nullable = false, length = 64)
	private String contentHash;

	@Column(name = "grid_json", nullable = false)
	private String gridJson;

	@Column(name = "info_json", nullable = false)
	private String infoJson;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt = Instant.now();

	protected MapVersion() {
	}

	public MapVersion(Long mapId, int number, String filename, String storedPath, String contentHash, String gridJson,
			String infoJson) {
		this.mapId = mapId;
		this.number = number;
		this.filename = filename;
		this.storedPath = storedPath;
		this.contentHash = contentHash;
		this.gridJson = gridJson;
		this.infoJson = infoJson;
	}

	public Long getId() {
		return id;
	}

	public Long getMapId() {
		return mapId;
	}

	public int getNumber() {
		return number;
	}

	public String getFilename() {
		return filename;
	}

	public String getStoredPath() {
		return storedPath;
	}

	public String getContentHash() {
		return contentHash;
	}

	public String getGridJson() {
		return gridJson;
	}

	public String getInfoJson() {
		return infoJson;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
