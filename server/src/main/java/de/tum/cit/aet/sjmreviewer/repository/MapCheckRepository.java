package de.tum.cit.aet.sjmreviewer.repository;

import de.tum.cit.aet.sjmreviewer.domain.MapCheck;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MapCheckRepository extends JpaRepository<MapCheck, Long> {

	List<MapCheck> findByVersionId(Long versionId);

	List<MapCheck> findByVersionIdIn(Collection<Long> versionIds);

	List<MapCheck> findByStatusOrderByIdAsc(String status);

	Optional<MapCheck> findByVersionIdAndCriterion(Long versionId, String criterion);

	@Modifying
	@Transactional
	@Query("update MapCheck c set c.status = :newStatus, c.attempts = :attempts "
			+ "where c.id = :checkId and c.status = :oldStatus")
	int moveStatus(@Param("checkId") Long id, @Param("oldStatus") String from, @Param("newStatus") String to,
			@Param("attempts") int attempts);
}
