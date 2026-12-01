package de.tum.cit.aet.sjmreviewer.web;

import de.tum.cit.aet.sjmreviewer.dto.ApiModels.MapDetail;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.MapRename;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.MapSummary;
import de.tum.cit.aet.sjmreviewer.service.MapService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class MapController {

	private final MapService maps;

	public MapController(MapService maps) {
		this.maps = maps;
	}

	@GetMapping("/api/sources")
	public List<String> listSources() {
		return maps.sources();
	}

	@GetMapping("/api/maps")
	public List<MapSummary> listMaps(@RequestParam(name = "source", required = false) String source) {
		return maps.list(source);
	}

	@GetMapping("/api/maps/{mapId}")
	public MapDetail getMap(@PathVariable("mapId") Long mapId,
			@RequestParam(name = "versionId", required = false) Long versionId) {
		return maps.get(mapId, versionId);
	}

	@DeleteMapping("/api/maps/{mapId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteMap(@PathVariable("mapId") Long mapId) {
		maps.delete(mapId);
	}

	@PatchMapping("/api/maps/{mapId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void renameMap(@PathVariable("mapId") Long mapId, @RequestBody MapRename body) {
		maps.rename(mapId, body.team());
	}

	@PostMapping("/api/versions/{versionId}/checks")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void startChecks(@PathVariable("versionId") Long versionId) {
		maps.startChecks(versionId);
	}
}
