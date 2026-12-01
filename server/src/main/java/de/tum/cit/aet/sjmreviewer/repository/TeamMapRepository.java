package de.tum.cit.aet.sjmreviewer.repository;

import de.tum.cit.aet.sjmreviewer.domain.TeamMap;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface TeamMapRepository extends JpaRepository<TeamMap, Long> {

	List<TeamMap> findAllByOrderByCreatedAtDescIdDesc();

	List<TeamMap> findBySourceOrderByCreatedAtDescIdDesc(String source);

	Optional<TeamMap> findFirstBySourceIgnoreCaseAndTeamIgnoreCaseOrderByIdAsc(String source, String team);

	@Query("select distinct m.source from TeamMap m order by m.source")
	List<String> findSources();
}
