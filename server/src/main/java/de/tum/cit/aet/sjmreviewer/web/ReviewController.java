package de.tum.cit.aet.sjmreviewer.web;

import de.tum.cit.aet.sjmreviewer.dto.ApiModels.Review;
import de.tum.cit.aet.sjmreviewer.service.ReviewService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReviewController {

	private final ReviewService reviews;

	public ReviewController(ReviewService reviews) {
		this.reviews = reviews;
	}

	@PutMapping("/api/versions/{versionId}/reviews/{criterion}")
	public Review saveReview(@PathVariable("versionId") Long versionId, @PathVariable("criterion") String criterion,
			@RequestBody Review body) {
		return reviews.save(versionId, criterion, body);
	}
}
