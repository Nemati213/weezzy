package ru.itmo.nemat.weezzy.recommendation.page;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ru.itmo.nemat.weezzy.common.pagination.CursorTokenCodec;
import ru.itmo.nemat.weezzy.recommendation.InvalidRecommendationCursorException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProfileRecommendationCursorCodecTests {
	private final ProfileRecommendationCursorCodec codec =
			new ProfileRecommendationCursorCodec(new CursorTokenCodec());
	private final UUID session = UUID.randomUUID();

	@Test
	void roundTripsAndAcceptsFirstPageOfEmptySession() {
		assertThat(codec.decode(codec.encode(session, 40)))
				.isEqualTo(new ProfileRecommendationCursor(session, 40));
		assertThat(codec.startOrdinal(null, session, 20, 0)).isZero();
		assertThat(codec.startOrdinal(codec.encode(session, 0), session, 20, 0)).isZero();
		assertThat(codec.startOrdinal(codec.encode(session, 40), session, 20, 41))
				.isEqualTo(40);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "%%%", "a", "eA=="})
	void rejectsInvalidEncoding(String encoded) {
		assertInvalid(encoded);
	}

	@ParameterizedTest
	@ValueSource(strings = {"-1", "+1", "01", "1.0", "", " 0", "2147483648", "one"})
	void rejectsInvalidOrdinal(String ordinal) {
		assertInvalid(raw("v1|profile-recommendation-page|" + session + "|" + ordinal));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"v2|profile-recommendation-page|%s|0",
			"v1|team-recommendation-page|%s|0",
			"v1|profile-recommendation-page|%s",
			"v1|profile-recommendation-page|%s|0|extra",
			"v1|profile-recommendation-page|1-1-1-1-1|0",
			"v1|profile-recommendation-page|invalid|0"
	})
	void rejectsWrongShapeVersionTypeOrUuid(String value) {
		assertInvalid(raw(value.formatted(session)));
	}

	@Test
	void rejectsOversizedCursorNegativeOrdinalAndAnotherSession() {
		assertInvalid("A".repeat(513));
		assertThatThrownBy(() -> codec.encode(session, -1))
				.isInstanceOf(InvalidRecommendationCursorException.class);
		String foreign = codec.encode(UUID.randomUUID(), 0);
		assertThatThrownBy(() -> codec.startOrdinal(foreign, session, 20, 40))
				.isInstanceOf(InvalidRecommendationCursorException.class);
	}

	@ParameterizedTest
	@ValueSource(ints = {1, 19, 21, 40, 60})
	void rejectsMisalignedAndOutOfRangeWindows(int start) {
		String cursor = codec.encode(session, start);
		assertThatThrownBy(() -> codec.startOrdinal(cursor, session, 20, 40))
				.isInstanceOf(InvalidRecommendationCursorException.class);
	}

	private void assertInvalid(String encoded) {
		assertThatThrownBy(() -> codec.decode(encoded))
				.isInstanceOf(InvalidRecommendationCursorException.class);
	}

	private String raw(String value) {
		return Base64.getUrlEncoder().withoutPadding()
				.encodeToString(value.getBytes(StandardCharsets.UTF_8));
	}
}
