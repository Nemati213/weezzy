package ru.itmo.nemat.weezzy.recommendation.cleanup;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ProfileRecommendationCleanupRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public List<UUID> lockExpiredSessions(LocalDateTime now, int batchSize) {
		return jdbc.queryForList("""
				SELECT id FROM profile_recommendation_sessions
				WHERE expires_at <= :now ORDER BY expires_at, id
				LIMIT :batchSize FOR UPDATE SKIP LOCKED
				""", Map.of("now", now, "batchSize", batchSize), UUID.class);
	}

	public int deleteEntries(List<UUID> sessionIds, int batchSize) {
		return jdbc.update("""
				DELETE FROM profile_recommendation_entries
				WHERE ctid = ANY (ARRAY(
				    SELECT candidate.ctid
				    FROM unnest(ARRAY[:sessionIds]::uuid[]) AS session(id)
				    CROSS JOIN LATERAL (
				        SELECT ctid FROM profile_recommendation_entries
				        WHERE session_id = session.id ORDER BY ordinal
				        LIMIT :batchSize FOR UPDATE SKIP LOCKED
				    ) candidate
				    LIMIT :batchSize
				))
				""", Map.of("sessionIds", sessionIds, "batchSize", batchSize));
	}

	public int deleteEmptySessions(List<UUID> sessionIds) {
		return jdbc.update("""
				DELETE FROM profile_recommendation_sessions session
				WHERE session.id IN (:sessionIds) AND NOT EXISTS (
				    SELECT 1 FROM profile_recommendation_entries entry
				    WHERE entry.session_id = session.id
				)
				""", Map.of("sessionIds", sessionIds));
	}

	public int deleteOldImpressions(LocalDateTime cutoff, int batchSize) {
		return jdbc.update("""
				DELETE FROM profile_recommendation_impressions impression
				USING (
				    SELECT source_profile_id, target_profile_id
				    FROM profile_recommendation_impressions
				    WHERE shown_at < :cutoff
				    ORDER BY shown_at, source_profile_id, target_profile_id
				    LIMIT :batchSize FOR UPDATE SKIP LOCKED
				) expired
				WHERE impression.source_profile_id = expired.source_profile_id
				  AND impression.target_profile_id = expired.target_profile_id
				  AND impression.shown_at < :cutoff
				""", Map.of("cutoff", cutoff, "batchSize", batchSize));
	}
}
