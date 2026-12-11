package ru.itmo.nemat.weezzy.recommendation.session;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationFilter;

import java.util.UUID;

@Service
@Validated
@RequiredArgsConstructor
public class ProfileRecommendationSessionService {
	private static final int MAX_ATTEMPTS = 3;
	private static final RecommendationFilter EMPTY_FILTER =
			new RecommendationFilter(null, null, null, null, null, null);

	private final ProfileRecommendationSessionCreator creator;

	@Transactional(propagation = Propagation.NEVER)
	public ProfileRecommendationSessionResult createForProfile(
			@NotNull UUID ownerProfileId,
			@NotNull UUID clientRequestId,
			@Min(1) @Max(50) int pageSize,
			@Valid RecommendationFilter filter
	) {
		RecommendationFilter effectiveFilter = filter == null ? EMPTY_FILTER : filter;
		for (int attempt = 1; ; attempt++) {
			try {
				return creator.create(
						ownerProfileId,
						clientRequestId,
						pageSize,
						effectiveFilter
				);
			} catch (TransientDataAccessException exception) {
				if (attempt == MAX_ATTEMPTS) {
					throw exception;
				}
			}
		}
	}
}
