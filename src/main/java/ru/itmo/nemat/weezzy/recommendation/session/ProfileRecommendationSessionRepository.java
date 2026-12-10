package ru.itmo.nemat.weezzy.recommendation.session;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Transactional(readOnly = true)
public interface ProfileRecommendationSessionRepository
		extends JpaRepository<ProfileRecommendationSession, UUID> {
	Optional<ProfileRecommendationSession> findByOwnerProfileIdAndClientRequestId(
			UUID ownerProfileId,
			UUID clientRequestId
	);

	@Query("""
			SELECT session FROM ProfileRecommendationSession session
			WHERE session.ownerProfileId = :ownerProfileId
				AND session.expiresAt > :now
			ORDER BY session.createdAt ASC, session.id ASC
			""")
	List<ProfileRecommendationSession> findActiveByOwner(
			@Param("ownerProfileId") UUID ownerProfileId,
			@Param("now") LocalDateTime now
	);

	@Modifying(flushAutomatically = true)
	@Transactional
	@Query("""
			DELETE FROM ProfileRecommendationSession session
			WHERE session.ownerProfileId = :ownerProfileId
			""")
	int deleteAllByOwnerProfileId(@Param("ownerProfileId") UUID ownerProfileId);
}
