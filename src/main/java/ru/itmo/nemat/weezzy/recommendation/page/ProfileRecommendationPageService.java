package ru.itmo.nemat.weezzy.recommendation.page;

import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import ru.itmo.nemat.weezzy.profile.ProfileService;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationSessionItemResponse;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationSessionPageResponse;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationEntry;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationEntryRepository;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSession;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionNotFoundException;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionRepository;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Validated
@RequiredArgsConstructor
public class ProfileRecommendationPageService {
	private final ProfileRecommendationSessionRepository sessions;
	private final ProfileRecommendationEntryRepository entries;
	private final ProfileRecommendationCardService cards;
	private final ProfileRecommendationCursorCodec cursors;
	private final ProfileService profileService;
	private final Clock clock;

	@Transactional
	public RecommendationSessionPageResponse findForProfile(
			@NotNull UUID ownerProfileId,
			@NotNull UUID sessionId,
			String cursor
	) {
		profileService.ensureOwnerAccessAllowed(ownerProfileId);
		ProfileRecommendationSession session = sessions
				.findOwnedByIdForUpdate(sessionId, ownerProfileId)
				.orElseThrow(ProfileRecommendationSessionNotFoundException::new);
		LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
		if (!session.getExpiresAt().isAfter(now)) {
			throw new ProfileRecommendationSessionNotFoundException();
		}

		int pageSize = session.getPageSize();
		int entryCount = session.getEntryCount();
		int start = cursors.startOrdinal(cursor, sessionId, pageSize, entryCount);
		int end = (int) Math.min((long) start + pageSize, entryCount);
		List<RecommendationSessionItemResponse> items = findItems(
				ownerProfileId,
				entries.findWindow(sessionId, start, end)
		);
		if (!items.isEmpty()) {
			entries.markDelivered(
					sessionId,
					items.stream().map(RecommendationSessionItemResponse::entryId).toList(),
					now
			);
		}

		return new RecommendationSessionPageResponse(
				sessionId,
				session.getCreatedAt(),
				session.getExpiresAt(),
				pageSize,
				entryCount,
				session.isSnapshotLimited(),
				items,
				cursors.encode(sessionId, start),
				end < entryCount ? cursors.encode(sessionId, end) : null,
				start > 0 ? cursors.encode(sessionId, start - pageSize) : null
		);
	}

	private List<RecommendationSessionItemResponse> findItems(
			UUID ownerProfileId,
			List<ProfileRecommendationEntry> window
	) {
		List<UUID> targetIds = window.stream()
				.map(ProfileRecommendationEntry::getTargetProfileId)
				.filter(Objects::nonNull)
				.toList();
		Map<UUID, ProfileRecommendationCard> cardsByProfileId = cards
				.findVisible(ownerProfileId, targetIds)
				.stream()
				.collect(Collectors.toMap(
						ProfileRecommendationCard::profileId,
						Function.identity()
				));
		return window.stream()
				.filter(entry -> cardsByProfileId.containsKey(entry.getTargetProfileId()))
				.map(entry -> {
					var card = cardsByProfileId.get(entry.getTargetProfileId());
					return RecommendationSessionItemResponse.from(
							entry.getId(),
							card.recommendation(),
							card.myVote(),
							card.matched()
					);
				})
				.toList();
	}
}
