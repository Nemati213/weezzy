package ru.itmo.nemat.weezzy.recommendation.session;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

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
}
