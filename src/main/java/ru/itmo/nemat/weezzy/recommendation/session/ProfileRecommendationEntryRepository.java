package ru.itmo.nemat.weezzy.recommendation.session;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Transactional(readOnly = true)
public interface ProfileRecommendationEntryRepository
		extends JpaRepository<ProfileRecommendationEntry, UUID> {
	@Query("""
			SELECT entry FROM ProfileRecommendationEntry entry
			WHERE entry.sessionId = :sessionId
				AND entry.ordinal >= :startInclusive
				AND entry.ordinal < :endExclusive
			ORDER BY entry.ordinal ASC
			""")
	List<ProfileRecommendationEntry> findWindow(
			@Param("sessionId") UUID sessionId,
			@Param("startInclusive") int startInclusive,
			@Param("endExclusive") int endExclusive
	);

	List<ProfileRecommendationEntry> findBySessionIdAndIdIn(
			UUID sessionId,
			Collection<UUID> ids
	);

	@Modifying(flushAutomatically = true)
	@Transactional
	@Query("""
			UPDATE ProfileRecommendationEntry entry
			SET entry.firstDeliveredAt = :deliveredAt
			WHERE entry.sessionId = :sessionId
				AND entry.id IN :entryIds
				AND entry.firstDeliveredAt IS NULL
			""")
	int markDelivered(
			@Param("sessionId") UUID sessionId,
			@Param("entryIds") Collection<UUID> entryIds,
			@Param("deliveredAt") LocalDateTime deliveredAt
	);
}
