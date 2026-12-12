package ru.itmo.nemat.weezzy.recommendation.cleanup;

public record ProfileRecommendationCleanupResult(long sessions, long entries, long impressions) {
	public boolean isEmpty() {
		return sessions == 0 && entries == 0 && impressions == 0;
	}

	public ProfileRecommendationCleanupResult plus(ProfileRecommendationCleanupResult other) {
		return new ProfileRecommendationCleanupResult(sessions + other.sessions,
				entries + other.entries, impressions + other.impressions);
	}
}
