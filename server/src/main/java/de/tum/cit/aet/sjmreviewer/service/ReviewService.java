package de.tum.cit.aet.sjmreviewer.service;

import de.tum.cit.aet.sjmreviewer.domain.MapReview;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.Feedback;
import de.tum.cit.aet.sjmreviewer.dto.ApiModels.Review;
import de.tum.cit.aet.sjmreviewer.repository.MapReviewRepository;
import de.tum.cit.aet.sjmreviewer.repository.MapVersionRepository;
import de.tum.cit.aet.sjmreviewer.web.ApiException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;

@Service
public class ReviewService {

	static final int MAX_NOTE = 10_000;

	static final int MAX_FEEDBACK = 4_000;

	private final MapReviewRepository reviews;

	private final MapVersionRepository versions;

	private final ObjectMapper json;

	public ReviewService(MapReviewRepository reviews, MapVersionRepository versions, ObjectMapper json) {
		this.reviews = reviews;
		this.versions = versions;
		this.json = json;
	}

	public Review save(Long versionId, String criterion, Review body) {
		if (!Criteria.isKnown(criterion)) {
			throw ApiException.badRequest("Unknown criterion.");
		}
		if (body == null) {
			throw ApiException.badRequest("The review is missing.");
		}
		Integer level = body.level();
		if (level != null && (level < 0 || level > 3)) {
			throw ApiException.badRequest("The level must be 0, 1, 2 or 3.");
		}
		String note = body.note() == null ? "" : body.note().replace("\0", "");
		if (note.length() > MAX_NOTE) {
			throw ApiException.badRequest("Keep the note under 10,000 characters.");
		}
		Feedback feedback = body.feedback() == null ? null
				: new Feedback(text(body.feedback().shows()), text(body.feedback().missing()),
						text(body.feedback().question()));
		if (!versions.existsById(versionId)) {
			throw ApiException.notFound("This version doesn't exist (any more).");
		}
		try {
			return view(store(versionId, criterion, level, note, feedback));
		}
		catch (DataIntegrityViolationException e) {
			return view(store(versionId, criterion, level, note, feedback));
		}
	}

	private MapReview store(Long versionId, String criterion, Integer level, String note, Feedback feedback) {
		MapReview review = reviews.findByVersionIdAndCriterion(versionId, criterion)
				.orElseGet(() -> new MapReview(versionId, criterion));
		review.setLevel(level);
		review.setNote(note);
		review.setFeedbackJson(feedback == null ? null : json.writeValueAsString(feedback));
		review.setUpdatedAt(Instant.now());
		return reviews.save(review);
	}

	private Review view(MapReview r) {
		Feedback feedback = r.getFeedbackJson() == null ? null : json.readValue(r.getFeedbackJson(), Feedback.class);
		return new Review(r.getLevel(), r.getNote(), feedback, r.getUpdatedAt());
	}

	private static String text(String value) {
		String text = value == null ? "" : value;
		if (text.length() > MAX_FEEDBACK) {
			throw ApiException.badRequest("Keep each part of the feedback under 4,000 characters.");
		}
		return text;
	}
}
