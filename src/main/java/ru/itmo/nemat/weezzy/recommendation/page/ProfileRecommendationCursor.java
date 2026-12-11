package ru.itmo.nemat.weezzy.recommendation.page;

import java.util.UUID;

public record ProfileRecommendationCursor(UUID sessionId, int startOrdinal) {
}
