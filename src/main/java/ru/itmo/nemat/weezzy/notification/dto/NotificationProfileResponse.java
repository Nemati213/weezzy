package ru.itmo.nemat.weezzy.notification.dto;

import ru.itmo.nemat.weezzy.profile.photo.dto.ProfilePhotoResponse;

import java.util.UUID;

public record NotificationProfileResponse(
		UUID profileId,
		String displayName,
		ProfilePhotoResponse photo
) {
}
