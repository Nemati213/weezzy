package ru.itmo.nemat.weezzy.recommendation.page;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.nemat.weezzy.connection.block.ProfileBlockService;
import ru.itmo.nemat.weezzy.connection.match.ProfileMatchService;
import ru.itmo.nemat.weezzy.connection.vote.ProfileVoteService;
import ru.itmo.nemat.weezzy.profile.Profile;
import ru.itmo.nemat.weezzy.profile.ProfileService;
import ru.itmo.nemat.weezzy.profile.ProfileStatus;
import ru.itmo.nemat.weezzy.profile.dto.ProfileResponse;
import ru.itmo.nemat.weezzy.profile.photo.ProfilePhotoService;
import ru.itmo.nemat.weezzy.profile.photo.dto.ProfilePhotoResponse;
import ru.itmo.nemat.weezzy.recommendation.RecommendationProperties;
import ru.itmo.nemat.weezzy.recommendation.dto.ProfileRecommendationReasonResponse;
import ru.itmo.nemat.weezzy.recommendation.dto.ProfileRecommendationResponse;
import ru.itmo.nemat.weezzy.recommendation.dto.ProfileRecommendationScoreBreakdownResponse;
import ru.itmo.nemat.weezzy.recommendation.dto.ProfileRecommendationSignalCountsResponse;
import ru.itmo.nemat.weezzy.user.AccountAccessService;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProfileRecommendationCardService {
	private final ProfileService profileService;
	private final AccountAccessService accountAccessService;
	private final ProfileBlockService blockService;
	private final ProfileVoteService voteService;
	private final ProfileMatchService matchService;
	private final ProfilePhotoService photoService;
	private final ProfileSignalMatchRepository signalMatchRepository;
	private final RecommendationProperties properties;

	@Transactional(readOnly = true)
	public List<ProfileRecommendationCard> findVisible(
			UUID viewerProfileId,
			Collection<UUID> targetProfileIds
	) {
		List<Profile> profiles = findVisibleProfiles(viewerProfileId, targetProfileIds);
		if (profiles.isEmpty()) {
			return List.of();
		}

		List<UUID> visibleIds = profiles.stream().map(Profile::getId).toList();
		var matchesByProfileId = signalMatchRepository
				.findMatches(viewerProfileId, visibleIds)
				.stream()
				.collect(Collectors.groupingBy(ProfileSignalMatch::profileId));
		var photosByProfileId = photoService.findReadyPhotosByProfileIds(visibleIds);
		var votes = voteService.findActionsByTargetProfileIds(viewerProfileId, visibleIds);
		var matchedIds = matchService.findMatchedProfileIds(viewerProfileId, visibleIds);

		return profiles.stream()
				.map(profile -> new ProfileRecommendationCard(
						recommendationFor(
								profile,
								matchesByProfileId.getOrDefault(profile.getId(), List.of()),
								photosByProfileId.getOrDefault(profile.getId(), List.of())
						),
						votes.get(profile.getId()),
						matchedIds.contains(profile.getId())
				))
				.toList();
	}

	@Transactional(readOnly = true)
	public Set<UUID> findVisibleProfileIds(
			UUID viewerProfileId,
			Collection<UUID> targetProfileIds
	) {
		return findVisibleProfiles(viewerProfileId, targetProfileIds).stream()
				.map(Profile::getId)
				.collect(Collectors.toSet());
	}

	private List<Profile> findVisibleProfiles(
			UUID viewerProfileId,
			Collection<UUID> targetProfileIds
	) {
		if (targetProfileIds.isEmpty()) {
			return List.of();
		}
		List<Profile> active = profileService.findAllByIds(targetProfileIds).stream()
				.filter(profile -> profile.getStatus() == ProfileStatus.ACTIVE)
				.toList();
		Set<UUID> restrictedUserIds = accountAccessService.findRestrictedUserIds(
				active.stream()
						.filter(profile -> profile.getUser() != null)
						.map(profile -> profile.getUser().getId())
						.toList()
		);
		Set<UUID> blockedIds = blockService.findProfileIdsBlockedBetween(
				viewerProfileId,
				active.stream().map(Profile::getId).toList()
		);
		return active.stream()
				.filter(profile -> !blockedIds.contains(profile.getId()))
				.filter(profile -> profile.getUser() == null
						|| !restrictedUserIds.contains(profile.getUser().getId()))
				.toList();
	}

	private ProfileRecommendationResponse recommendationFor(
			Profile profile,
			List<ProfileSignalMatch> matches,
			List<ProfilePhotoResponse> photos
	) {
		List<String> skills = namesOf(matches, ProfileSignalMatch.Kind.SKILL);
		List<String> interests = namesOf(matches, ProfileSignalMatch.Kind.INTEREST);
		List<String> goals = namesOf(matches, ProfileSignalMatch.Kind.GOAL);
		RecommendationProperties.Weights weights = properties.weights();
		var breakdown = new ProfileRecommendationScoreBreakdownResponse(
				skills.size() * weights.skill(),
				interests.size() * weights.interest(),
				goals.size() * weights.goal()
		);
		return new ProfileRecommendationResponse(
				ProfileResponse.from(profile, photos),
				breakdown.skills() + breakdown.interests() + breakdown.goals(),
				skills,
				interests,
				goals,
				new ProfileRecommendationReasonResponse(
						breakdown,
						new ProfileRecommendationSignalCountsResponse(
								skills.size(),
								interests.size(),
								goals.size()
						)
				)
		);
	}

	private List<String> namesOf(
			List<ProfileSignalMatch> matches,
			ProfileSignalMatch.Kind kind
	) {
		return matches.stream()
				.filter(match -> match.kind() == kind)
				.map(ProfileSignalMatch::name)
				.sorted()
				.toList();
	}
}
