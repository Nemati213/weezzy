package ru.itmo.nemat.weezzy.recommendation.session;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.nemat.weezzy.profile.ProfileNotFoundException;
import ru.itmo.nemat.weezzy.profile.ProfileService;
import ru.itmo.nemat.weezzy.recommendation.RankedProfileProjection;
import ru.itmo.nemat.weezzy.recommendation.RecommendationProperties;
import ru.itmo.nemat.weezzy.recommendation.RecommendationRankingRepository;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationFilter;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProfileRecommendationSessionCreator {
	private final ProfileRecommendationSessionRepository sessions;
	private final ProfileRecommendationSessionWriteRepository writer;
	private final RecommendationRankingRepository rankingRepository;
	private final RecommendationProperties properties;
	private final ProfileService profileService;
	private final Clock clock;

	@Transactional(
			isolation = Isolation.REPEATABLE_READ,
			propagation = Propagation.REQUIRES_NEW
	)
	public ProfileRecommendationSessionResult create(
			UUID ownerProfileId,
			UUID clientRequestId,
			int pageSize,
			RecommendationFilter filter
	) {
		if (!writer.serializeOwner(ownerProfileId)) {
			throw new ProfileNotFoundException(ownerProfileId);
		}
		profileService.ensureOwnerAccessAllowed(ownerProfileId);

		LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
		var existing = sessions.findByOwnerProfileIdAndClientRequestId(
				ownerProfileId,
				clientRequestId
		);
		if (existing.isPresent()) {
			return replay(existing.get(), pageSize, filter, now);
		}

		int maxEntries = properties.session().maxEntries();
		List<UUID> ranked = rankingRepository.findRankedProfiles(
				ownerProfileId,
				null,
				maxEntries + 1,
				filter,
				now.minus(properties.impressionCooldown())
		).stream().map(RankedProfileProjection::profileId).toList();
		boolean snapshotLimited = ranked.size() > maxEntries;
		List<UUID> targetIds = snapshotLimited ? ranked.subList(0, maxEntries) : ranked;

		var session = new ProfileRecommendationSession();
		session.setOwnerProfileId(ownerProfileId);
		session.setClientRequestId(clientRequestId);
		session.setFilter(filter);
		session.setPageSize(pageSize);
		session.setEntryCount(targetIds.size());
		session.setSnapshotLimited(snapshotLimited);
		session.setCreatedAt(now);
		session.setExpiresAt(now.plus(properties.session().ttl())
				.truncatedTo(ChronoUnit.MICROS));
		sessions.saveAndFlush(session);
		writer.insertEntries(session.getId(), targetIds);
		evictOldest(session, now);
		return ProfileRecommendationSessionResult.from(session, true);
	}

	private ProfileRecommendationSessionResult replay(
			ProfileRecommendationSession session,
			int pageSize,
			RecommendationFilter filter,
			LocalDateTime now
	) {
		if (!session.getExpiresAt().isAfter(now)) {
			throw new ProfileRecommendationSessionNotFoundException();
		}
		if (session.getPageSize() != pageSize || !session.getFilter().equals(filter)) {
			throw new ProfileRecommendationSessionConflictException();
		}
		return ProfileRecommendationSessionResult.from(session, false);
	}

	private void evictOldest(ProfileRecommendationSession created, LocalDateTime now) {
		List<UUID> others = sessions.findActiveByOwner(created.getOwnerProfileId(), now)
				.stream()
				.map(ProfileRecommendationSession::getId)
				.filter(id -> !id.equals(created.getId()))
				.toList();
		int removeCount = others.size() + 1 - properties.session().maxActivePerProfile();
		if (removeCount > 0) {
			sessions.deleteAllByIdInBatch(others.subList(0, removeCount));
		}
	}
}
