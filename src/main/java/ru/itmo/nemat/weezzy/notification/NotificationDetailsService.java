package ru.itmo.nemat.weezzy.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.nemat.weezzy.connection.block.ProfileBlockService;
import ru.itmo.nemat.weezzy.notification.NotificationDetailsRepository.LocationView;
import ru.itmo.nemat.weezzy.notification.NotificationDetailsRepository.ProfileReference;
import ru.itmo.nemat.weezzy.notification.NotificationDetailsRepository.TeamPositionView;
import ru.itmo.nemat.weezzy.notification.dto.NotificationLocationResponse;
import ru.itmo.nemat.weezzy.notification.dto.NotificationProfileResponse;
import ru.itmo.nemat.weezzy.notification.dto.NotificationResponse;
import ru.itmo.nemat.weezzy.notification.dto.NotificationTeamResponse;
import ru.itmo.nemat.weezzy.profile.Profile;
import ru.itmo.nemat.weezzy.profile.ProfileService;
import ru.itmo.nemat.weezzy.profile.ProfileStatus;
import ru.itmo.nemat.weezzy.profile.photo.ProfilePhotoService;
import ru.itmo.nemat.weezzy.profile.photo.dto.ProfilePhotoResponse;
import ru.itmo.nemat.weezzy.user.AccountAccessService;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NotificationDetailsService {
	private final NotificationDetailsRepository repository;
	private final ProfileService profileService;
	private final ProfilePhotoService photoService;
	private final ProfileBlockService blockService;
	private final AccountAccessService accountAccessService;

	@Transactional(readOnly = true)
	public List<NotificationResponse> toResponses(
			UUID recipientUserId,
			List<Notification> notifications
	) {
		Map<UUID, UUID> applicants = profileReferences(
				repository::findApplicants,
				ids(notifications, NotificationReferences::applicationId)
		);
		Map<UUID, UUID> invitees = profileReferences(
				repository::findInvitees,
				ids(notifications, NotificationReferences::invitationId)
		);
		Map<UUID, NotificationProfileResponse> profiles = visibleProfiles(
				recipientUserId,
				notifications.stream()
						.map(notification -> profileId(notification, applicants, invitees))
						.filter(id -> id != null)
						.collect(Collectors.toSet())
		);
		Map<UUID, NotificationTeamResponse> teams = teams(
				ids(notifications, NotificationReferences::teamPositionId)
		);
		Map<UUID, NotificationLocationResponse> locations = locations(notifications);

		return notifications.stream()
				.map(notification -> NotificationResponse.from(
						notification,
						lookup(profiles, profileId(notification, applicants, invitees)),
						lookup(teams, NotificationReferences.teamPositionId(notification)),
						location(notification, locations)
				))
				.toList();
	}

	@Transactional(readOnly = true)
	public NotificationResponse toResponse(UUID recipientUserId, Notification notification) {
		return toResponses(recipientUserId, List.of(notification)).getFirst();
	}

	private Map<UUID, UUID> profileReferences(
			Function<Collection<UUID>, List<ProfileReference>> query,
			Set<UUID> ids
	) {
		if (ids.isEmpty()) {
			return Map.of();
		}
		return query.apply(ids).stream().collect(Collectors.toMap(
				ProfileReference::getSourceId,
				ProfileReference::getProfileId
		));
	}

	private Map<UUID, NotificationProfileResponse> visibleProfiles(
			UUID recipientUserId,
			Set<UUID> profileIds
	) {
		if (profileIds.isEmpty()) {
			return Map.of();
		}
		List<Profile> profiles = profileService.findAllByIds(profileIds).stream()
				.filter(profile -> profile.getStatus() != ProfileStatus.DELETED)
				.filter(profile -> profile.getUser() != null)
				.toList();
		Set<UUID> restrictedUserIds = accountAccessService.findRestrictedUserIds(
				profiles.stream()
						.map(profile -> profile.getUser().getId())
						.collect(Collectors.toSet())
		);
		Set<UUID> blockedProfileIds = profileService.findOptionalIdByUserId(recipientUserId)
				.map(viewerId -> blockService.findProfileIdsBlockedBetween(
						viewerId,
						profiles.stream().map(Profile::getId).toList()
				))
				.orElse(Set.of());
		List<Profile> visible = profiles.stream()
				.filter(profile -> !restrictedUserIds.contains(profile.getUser().getId()))
				.filter(profile -> !blockedProfileIds.contains(profile.getId()))
				.toList();
		Map<UUID, List<ProfilePhotoResponse>> photos = photoService.findReadyPhotosByProfileIds(
				visible.stream().map(Profile::getId).toList()
		);
		return visible.stream().collect(Collectors.toMap(
				Profile::getId,
				profile -> new NotificationProfileResponse(
						profile.getId(),
						profile.getDisplayName(),
						avatar(photos.getOrDefault(profile.getId(), List.of()))
				)
		));
	}

	private Map<UUID, NotificationTeamResponse> teams(Set<UUID> positionIds) {
		if (positionIds.isEmpty()) {
			return Map.of();
		}
		return repository.findTeamPositions(positionIds).stream().collect(Collectors.toMap(
				TeamPositionView::getPositionId,
				view -> new NotificationTeamResponse(
						view.getTeamId(),
						view.getTeamName(),
						view.getPositionId(),
						view.getPositionName()
				)
		));
	}

	private Map<UUID, NotificationLocationResponse> locations(List<Notification> notifications) {
		Set<UUID> locationIds = ids(notifications, NotificationReferences::locationId);
		Set<UUID> requestIds = ids(notifications, NotificationReferences::lunchRequestId);
		List<LocationView> views = new ArrayList<>();
		if (!locationIds.isEmpty()) {
			views.addAll(repository.findLocations(locationIds));
		}
		if (!requestIds.isEmpty()) {
			views.addAll(repository.findLunchRequestLocations(requestIds));
		}
		return views.stream().collect(Collectors.toMap(
				LocationView::getSourceId,
				view -> new NotificationLocationResponse(view.getLocationId(), view.getName()),
				(first, second) -> first
		));
	}

	private static NotificationLocationResponse location(
			Notification notification,
			Map<UUID, NotificationLocationResponse> locations
	) {
		UUID locationId = NotificationReferences.locationId(notification);
		return lookup(locations, locationId != null
				? locationId
				: NotificationReferences.lunchRequestId(notification));
	}

	private static UUID profileId(
			Notification notification,
			Map<UUID, UUID> applicants,
			Map<UUID, UUID> invitees
	) {
		UUID profileId = NotificationReferences.profileId(notification);
		if (profileId != null) {
			return profileId;
		}
		UUID applicationId = NotificationReferences.applicationId(notification);
		if (applicationId != null) {
			return applicants.get(applicationId);
		}
		return lookup(invitees, NotificationReferences.invitationId(notification));
	}

	private static ProfilePhotoResponse avatar(List<ProfilePhotoResponse> photos) {
		return photos.stream()
				.filter(ProfilePhotoResponse::avatar)
				.findFirst()
				.orElse(photos.isEmpty() ? null : photos.getFirst());
	}

	private static Set<UUID> ids(
			List<Notification> notifications,
			Function<Notification, UUID> extractor
	) {
		Set<UUID> ids = new HashSet<>();
		for (Notification notification : notifications) {
			UUID id = extractor.apply(notification);
			if (id != null) {
				ids.add(id);
			}
		}
		return ids;
	}

	private static <T> T lookup(Map<UUID, T> values, UUID id) {
		return id == null ? null : values.get(id);
	}
}
