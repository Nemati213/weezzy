package ru.itmo.nemat.weezzy.recommendation.page;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ru.itmo.nemat.weezzy.common.pagination.CursorTokenCodec;
import ru.itmo.nemat.weezzy.recommendation.InvalidRecommendationCursorException;

import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ProfileRecommendationCursorCodec {
	private static final String CURSOR_TYPE = "profile-recommendation-page";
	private static final int MAX_LENGTH = 512;

	private final CursorTokenCodec tokens;

	public String encode(UUID sessionId, int startOrdinal) {
		if (startOrdinal < 0) {
			throw new InvalidRecommendationCursorException();
		}
		return tokens.encode(
				CURSOR_TYPE,
				List.of(sessionId.toString(), Integer.toString(startOrdinal))
		);
	}

	public ProfileRecommendationCursor decode(String encoded) {
		if (encoded == null) {
			return null;
		}
		if (encoded.isBlank() || encoded.length() > MAX_LENGTH) {
			throw new InvalidRecommendationCursorException();
		}
		try {
			List<String> values = tokens.decode(encoded, CURSOR_TYPE, 2);
			UUID sessionId = UUID.fromString(values.getFirst());
			if (!sessionId.toString().equalsIgnoreCase(values.getFirst())
					|| !values.getLast().matches("0|[1-9][0-9]{0,9}")) {
				throw new InvalidRecommendationCursorException();
			}
			return new ProfileRecommendationCursor(
					sessionId,
					Integer.parseInt(values.getLast())
			);
		} catch (IllegalArgumentException exception) {
			throw new InvalidRecommendationCursorException();
		}
	}

	public int startOrdinal(
			String encoded,
			UUID sessionId,
			int pageSize,
			int entryCount
	) {
		ProfileRecommendationCursor cursor = decode(encoded);
		if (cursor == null) {
			return 0;
		}
		int start = cursor.startOrdinal();
		if (!cursor.sessionId().equals(sessionId)
				|| start % pageSize != 0
				|| (start > 0 && start >= entryCount)) {
			throw new InvalidRecommendationCursorException();
		}
		return start;
	}
}
