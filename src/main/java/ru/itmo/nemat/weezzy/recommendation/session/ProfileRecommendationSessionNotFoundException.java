package ru.itmo.nemat.weezzy.recommendation.session;

import ru.itmo.nemat.weezzy.common.exception.NotFoundException;

public class ProfileRecommendationSessionNotFoundException extends NotFoundException {
	public ProfileRecommendationSessionNotFoundException() {
		super("Recommendation session not found");
	}
}
