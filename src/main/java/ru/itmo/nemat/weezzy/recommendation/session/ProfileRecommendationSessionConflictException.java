package ru.itmo.nemat.weezzy.recommendation.session;

import ru.itmo.nemat.weezzy.common.exception.ConflictException;

public class ProfileRecommendationSessionConflictException extends ConflictException {
	public ProfileRecommendationSessionConflictException() {
		super("This clientRequestId was already used with a different pageSize or filter");
	}
}
