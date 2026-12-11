package ru.itmo.nemat.weezzy.recommendation.dto;

import ru.itmo.nemat.weezzy.connection.vote.ProfileVoteAction;
import ru.itmo.nemat.weezzy.profile.dto.ProfileResponse;

import java.util.List;
import java.util.UUID;

public record RecommendationSessionItemResponse(
		UUID entryId,
		ProfileResponse profile,
		int score,
		List<String> matchedSkills,
		List<String> matchedInterests,
		List<String> matchedGoals,
		ProfileRecommendationReasonResponse reason,
		ProfileVoteAction myVote,
		boolean matched
) {
	public static RecommendationSessionItemResponse from(
			UUID entryId,
			ProfileRecommendationResponse recommendation,
			ProfileVoteAction myVote,
			boolean matched
	) {
		return new RecommendationSessionItemResponse(
				entryId,
				recommendation.profile(),
				recommendation.score(),
				recommendation.matchedSkills(),
				recommendation.matchedInterests(),
				recommendation.matchedGoals(),
				recommendation.reason(),
				myVote,
				matched
		);
	}
}
