package ru.itmo.nemat.weezzy.recommendation.impression;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.nemat.weezzy.connection.event.ProfileInteractionEventType;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ProfileRecommendationImpressionWriteRepository {
	private final NamedParameterJdbcTemplate jdbc;

	public void record(
			UUID ownerProfileId,
			UUID sessionId,
			Collection<UUID> entryIds,
			LocalDateTime now
	) {
		jdbc.update("""
				WITH shown AS (
				    UPDATE profile_recommendation_entries
				    SET first_shown_at = GREATEST(:now, first_delivered_at)
				    WHERE session_id = :sessionId AND id IN (:entryIds)
				      AND target_profile_id IS NOT NULL
				      AND first_delivered_at IS NOT NULL
				      AND first_shown_at IS NULL
				    RETURNING target_profile_id, first_shown_at
				), history AS (
				    INSERT INTO profile_recommendation_impressions
				        (source_profile_id, target_profile_id, shown_at)
				    SELECT :ownerProfileId, target_profile_id, first_shown_at
				    FROM shown ORDER BY target_profile_id
				    ON CONFLICT (source_profile_id, target_profile_id) DO UPDATE
				    SET shown_at = GREATEST(
				        profile_recommendation_impressions.shown_at, EXCLUDED.shown_at)
				)
				INSERT INTO profile_interaction_events
				    (id, source_profile_id, target_profile_id, event_type, occurred_at)
				SELECT gen_random_uuid(), :ownerProfileId, target_profile_id,
				       :eventType, first_shown_at
				FROM shown
				""", Map.of(
				"ownerProfileId", ownerProfileId,
				"sessionId", sessionId,
				"entryIds", entryIds,
				"now", now,
				"eventType", ProfileInteractionEventType.RECOMMENDATION_IMPRESSION.name()
		));
	}
}
