package de.tum.cit.aet.sjmreviewer.web;

import de.tum.cit.aet.sjmreviewer.service.ExportService;
import de.tum.cit.aet.sjmreviewer.service.ExportService.Export;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ExportController {

	static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

	private final ExportService exports;

	public ExportController(ExportService exports) {
		this.exports = exports;
	}

	@GetMapping("/api/export")
	public ResponseEntity<byte[]> exportScores(@RequestParam(name = "source", required = false) String source) {
		Export export = exports.export(source);
		return ResponseEntity.ok().contentType(MediaType.parseMediaType(XLSX))
				.header(HttpHeaders.CONTENT_DISPOSITION,
						ContentDisposition.attachment().filename(export.filename()).build().toString())
				.body(export.bytes());
	}
}
