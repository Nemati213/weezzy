package ru.itmo.nemat.weezzy.notification.dto;

import java.util.UUID;

public record NotificationLocationResponse(
		UUID locationId,
		String name
) {
}
