package ru.itmo.nemat.weezzy.team.position;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface TeamPositionRepository extends JpaRepository<TeamPosition, UUID> {
	List<TeamPosition> findByTeamIdOrderByCreatedAtAscIdAsc(UUID teamId);

	List<TeamPosition> findByIdInAndTeamId(Collection<UUID> ids, UUID teamId);

	@Query("""
			SELECT new ru.itmo.nemat.weezzy.team.position.TeamCapacity(
			    position.team.id, SUM(position.capacity))
			FROM TeamPosition position WHERE position.team.id IN :teamIds
			GROUP BY position.team.id
			""")
	List<TeamCapacity> sumCapacityByTeams(@Param("teamIds") Collection<UUID> teamIds);
}
