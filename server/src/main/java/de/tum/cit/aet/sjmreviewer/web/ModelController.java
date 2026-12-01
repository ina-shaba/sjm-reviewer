package de.tum.cit.aet.sjmreviewer.web;

import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ModelChoice;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ModelOffer;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ModelServerTry;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ModelStatus;
import de.tum.cit.aet.sjmreviewer.service.ModelService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ModelController {

	private final ModelService model;

	public ModelController(ModelService model) {
		this.model = model;
	}

	@GetMapping("/api/model")
	public ModelStatus getModel() {
		return model.status();
	}

	@PutMapping("/api/model")
	public ModelStatus saveModel(@RequestBody ModelChoice body) {
		return model.choose(body.baseUrl(), body.model(), body.key());
	}

	@PostMapping("/api/model/try")
	public ModelOffer tryModelServer(@RequestBody ModelServerTry body) {
		return model.offer(body.baseUrl(), body.key());
	}

	@DeleteMapping("/api/model/key")
	public ModelStatus deleteModelKey() {
		return model.deleteKey();
	}
}
