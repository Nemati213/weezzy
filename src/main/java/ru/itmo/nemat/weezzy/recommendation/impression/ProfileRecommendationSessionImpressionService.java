package ru.itmo.nemat.weezzy.recommendation.impression;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import ru.itmo.nemat.weezzy.profile.ProfileNotFoundException;
import ru.itmo.nemat.weezzy.profile.ProfileService;
import ru.itmo.nemat.weezzy.recommendation.page.ProfileRecommendationCardService;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationEntry;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationEntryRepository;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionNotFoundException;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionRepository;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionWriteRepository;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@Validated
@RequiredArgsConstructor
public class ProfileRecommendationSessionImpressionService {
	private final ProfileRecommendationSessionWriteRepository sessionWriter;
	private final ProfileRecommendationSessionRepository sessions;
	private final ProfileRecommendationEntryRepository entries;
	private final ProfileRecommendationCardService cards;
	private final ProfileRecommendationImpressionWriteRepository writer;
	private final ProfileService profileService;
	private final Clock clock;

	@Transactional
	public void recordForProfile(
			@NotNull UUID ownerProfileId,
			@NotNull UUID sessionId,
			@NotNull @Size(min = 1, max = 50) List<@NotNull UUID> entryIds
	) {
		if (new HashSet<>(entryIds).size() != entryIds.size()) {
			throw new DuplicateProfileRecommendationImpressionException();
		}
		if (!sessionWriter.serializeOwner(ownerProfileId)) {
			throw new ProfileNotFoundException(ownerProfileId);
		}
		profileService.ensureOwnerAccessAllowed(ownerProfileId);
		var session = sessions.findOwnedByIdForUpdate(sessionId, ownerProfileId)
				.orElseThrow(ProfileRecommendationSessionNotFoundException::new);
		LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
		if (!session.getExpiresAt().isAfter(now)) {
			throw new ProfileRecommendationSessionNotFoundException();
		}

		List<ProfileRecommendationEntry> requested = entries
				.findBySessionIdAndIdIn(sessionId, entryIds);
		if (requested.size() != entryIds.size() || requested.stream()
				.anyMatch(entry -> entry.getFirstDeliveredAt() == null)) {
			throw new ProfileRecommendationEntryNotFoundException();
		}
		List<ProfileRecommendationEntry> pending = requested.stream()
				.filter(entry -> entry.getFirstShownAt() == null)
				.filter(entry -> entry.getTargetProfileId() != null)
				.toList();
		Set<UUID> visibleIds = cards.findVisibleProfileIds(
				ownerProfileId,
				pending.stream().map(ProfileRecommendationEntry::getTargetProfileId).toList()
		);
		List<UUID> shownIds = pending.stream()
				.filter(entry -> visibleIds.contains(entry.getTargetProfileId()))
				.map(ProfileRecommendationEntry::getId)
				.toList();
		if (!shownIds.isEmpty()) {
			writer.record(ownerProfileId, sessionId, shownIds, now);
		}
	}
}
