package ru.itmo.nemat.weezzy.recommendation.page;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class ProfileSignalMatchRepository {
	private static final String MATCHES_SQL = """
			SELECT candidate.profile_id, 'SKILL' AS kind, signal.name
			FROM profile_skills source
			JOIN profile_skills candidate ON candidate.skill_id = source.skill_id
			JOIN skills signal ON signal.id = source.skill_id
			WHERE source.profile_id = :sourceProfileId
				AND candidate.profile_id IN (:candidateIds)
			UNION ALL
			SELECT candidate.profile_id, 'INTEREST' AS kind, signal.name
			FROM profile_interests source
			JOIN profile_interests candidate
				ON candidate.interest_id = source.interest_id
			JOIN interests signal ON signal.id = source.interest_id
			WHERE source.profile_id = :sourceProfileId
				AND candidate.profile_id IN (:candidateIds)
			UNION ALL
			SELECT candidate.profile_id, 'GOAL' AS kind, signal.name
			FROM profile_goals source
			JOIN profile_goals candidate ON candidate.goal_id = source.goal_id
			JOIN goals signal ON signal.id = source.goal_id
			WHERE source.profile_id = :sourceProfileId
				AND candidate.profile_id IN (:candidateIds)
			""";

	private final NamedParameterJdbcTemplate jdbcTemplate;

	public List<ProfileSignalMatch> findMatches(
			UUID sourceProfileId,
			Collection<UUID> candidateIds
	) {
		if (candidateIds.isEmpty()) {
			return List.of();
		}
		return jdbcTemplate.query(
				MATCHES_SQL,
				new MapSqlParameterSource()
						.addValue("sourceProfileId", sourceProfileId)
						.addValue("candidateIds", candidateIds),
				(resultSet, rowNumber) -> new ProfileSignalMatch(
						resultSet.getObject("profile_id", UUID.class),
						ProfileSignalMatch.Kind.valueOf(resultSet.getString("kind")),
						resultSet.getString("name")
				)
		);
	}
}
