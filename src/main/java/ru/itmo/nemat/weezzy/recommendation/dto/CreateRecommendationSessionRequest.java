package ru.itmo.nemat.weezzy.recommendation.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CreateRecommendationSessionRequest(
		@NotNull UUID clientRequestId,
		@Min(1) @Max(50) Integer pageSize,
		@Valid RecommendationFilter filter
) {
	public CreateRecommendationSessionRequest {
		if (pageSize == null) {
			pageSize = 20;
		}
	}
}
