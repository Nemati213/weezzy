package ru.itmo.nemat.weezzy.notification.dto;

import java.util.UUID;

public record NotificationTeamResponse(
		UUID teamId,
		String name,
		UUID positionId,
		String positionName
) {
}
