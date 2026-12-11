package ru.itmo.nemat.weezzy.recommendation.impression;

import ru.itmo.nemat.weezzy.common.exception.BadRequestException;

public class DuplicateProfileRecommendationImpressionException extends BadRequestException {
	public DuplicateProfileRecommendationImpressionException() {
		super("entryIds must be distinct");
	}
}
