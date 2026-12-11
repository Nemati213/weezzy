package ru.itmo.nemat.weezzy.recommendation.page;

import ru.itmo.nemat.weezzy.connection.vote.ProfileVoteAction;
import ru.itmo.nemat.weezzy.recommendation.dto.ProfileRecommendationResponse;

import java.util.UUID;

public record ProfileRecommendationCard(
		ProfileRecommendationResponse recommendation,
		ProfileVoteAction myVote,
		boolean matched
) {
	public UUID profileId() {
		return recommendation.profile().id();
	}
}
