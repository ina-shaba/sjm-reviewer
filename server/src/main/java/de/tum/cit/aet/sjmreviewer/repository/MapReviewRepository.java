package de.tum.cit.aet.sjmreviewer.repository;

import de.tum.cit.aet.sjmreviewer.domain.MapReview;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MapReviewRepository extends JpaRepository<MapReview, Long> {

	List<MapReview> findByVersionId(Long versionId);

	List<MapReview> findByVersionIdIn(Collection<Long> versionIds);

	Optional<MapReview> findByVersionIdAndCriterion(Long versionId, String criterion);
}
