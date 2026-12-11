package ru.itmo.nemat.weezzy.recommendation.session;

import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationFilter;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProfileRecommendationSessionRetryTests {
	private final ProfileRecommendationSessionCreator creator =
			mock(ProfileRecommendationSessionCreator.class);
	private final ProfileRecommendationSessionService service =
			new ProfileRecommendationSessionService(creator);
	private final UUID owner = UUID.randomUUID();
	private final UUID key = UUID.randomUUID();
	private final RecommendationFilter filter =
			new RecommendationFilter(null, null, null, null, null, null);

	@Test
	void retriesTransientConflictWithTheSameRequest() {
		var result = new ProfileRecommendationSessionResult(
				UUID.randomUUID(), null, null, 20, 0, false, true);
		when(creator.create(owner, key, 20, filter))
				.thenThrow(new CannotAcquireLockException("retry"))
				.thenReturn(result);

		assertThat(service.createForProfile(owner, key, 20, filter)).isSameAs(result);
		verify(creator, times(2)).create(owner, key, 20, filter);
	}

	@Test
	void limitsRetriesAndPreservesTheFailure() {
		var failure = new CannotAcquireLockException("retry");
		when(creator.create(owner, key, 20, filter)).thenThrow(failure);

		assertThatThrownBy(() -> service.createForProfile(owner, key, 20, filter))
				.isSameAs(failure);
		verify(creator, times(3)).create(owner, key, 20, filter);
	}

	@Test
	void businessConflictsAreNotRetried() {
		when(creator.create(owner, key, 20, filter))
				.thenThrow(new ProfileRecommendationSessionConflictException());

		assertThatThrownBy(() -> service.createForProfile(owner, key, 20, filter))
				.isInstanceOf(ProfileRecommendationSessionConflictException.class);
		verify(creator).create(owner, key, 20, filter);
	}
}
