package de.tum.cit.aet.sjmreviewer.repository;

import de.tum.cit.aet.sjmreviewer.domain.MapVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MapVersionRepository extends JpaRepository<MapVersion, Long> {

	List<MapVersion> findByMapIdOrderByNumberAsc(Long mapId);

	List<MapVersion> findByMapIdIn(Collection<Long> mapIds);

	Optional<MapVersion> findFirstByMapIdOrderByNumberDesc(Long mapId);
}
