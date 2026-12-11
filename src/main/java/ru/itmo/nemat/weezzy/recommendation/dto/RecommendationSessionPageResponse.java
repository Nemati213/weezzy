package ru.itmo.nemat.weezzy.recommendation.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record RecommendationSessionPageResponse(
		UUID sessionId,
		LocalDateTime createdAt,
		LocalDateTime expiresAt,
		int pageSize,
		int entryCount,
		boolean snapshotLimited,
		List<RecommendationSessionItemResponse> items,
		String pageCursor,
		String nextCursor,
		String previousCursor
) {
	public RecommendationSessionPageResponse {
		items = List.copyOf(items);
	}
}
