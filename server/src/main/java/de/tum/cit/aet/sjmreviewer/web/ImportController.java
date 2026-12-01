package de.tum.cit.aet.sjmreviewer.web;

import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ImportConfirm;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ImportPreview;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ImportResult;
import de.tum.cit.aet.sjmreviewer.service.ImportService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
public class ImportController {

	private final ImportService imports;

	public ImportController(ImportService imports) {
		this.imports = imports;
	}

	@PostMapping(path = "/api/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ImportPreview startImport(@RequestParam(name = "files", required = false) List<MultipartFile> files,
			@RequestParam(name = "source", required = false) String source) {
		return imports.start(files, source);
	}

	@PostMapping("/api/imports/{importId}/preview")
	public ImportPreview previewImport(@PathVariable("importId") String importId, @RequestBody ImportConfirm body) {
		return imports.preview(importId, body);
	}

	@PostMapping("/api/imports/{importId}")
	public ImportResult confirmImport(@PathVariable("importId") String importId, @RequestBody ImportConfirm body) {
		return imports.confirm(importId, body);
	}

	@DeleteMapping("/api/imports/{importId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void cancelImport(@PathVariable("importId") String importId) {
		imports.cancel(importId);
	}
}
