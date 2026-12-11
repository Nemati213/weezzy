package ru.itmo.nemat.weezzy.recommendation.impression;

import ru.itmo.nemat.weezzy.common.exception.NotFoundException;

public class ProfileRecommendationEntryNotFoundException extends NotFoundException {
	public ProfileRecommendationEntryNotFoundException() {
		super("Recommendation entry not found");
	}
}
