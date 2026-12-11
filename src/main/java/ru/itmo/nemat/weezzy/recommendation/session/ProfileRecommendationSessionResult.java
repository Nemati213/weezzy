package ru.itmo.nemat.weezzy.recommendation.session;

import java.time.LocalDateTime;
import java.util.UUID;

public record ProfileRecommendationSessionResult(
		UUID sessionId,
		LocalDateTime createdAt,
		LocalDateTime expiresAt,
		int pageSize,
		int entryCount,
		boolean snapshotLimited,
		boolean created
) {
	static ProfileRecommendationSessionResult from(
			ProfileRecommendationSession session,
			boolean created
	) {
		return new ProfileRecommendationSessionResult(
				session.getId(),
				session.getCreatedAt(),
				session.getExpiresAt(),
				session.getPageSize(),
				session.getEntryCount(),
				session.isSnapshotLimited(),
				created
		);
	}
}
