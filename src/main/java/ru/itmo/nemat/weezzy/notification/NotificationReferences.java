package ru.itmo.nemat.weezzy.notification;

import java.util.UUID;

final class NotificationReferences {
	private NotificationReferences() {
	}

	static UUID profileId(Notification notification) {
		return switch (notification.getType()) {
			case NEW_LIKE -> uuid(notification, "sourceProfileId");
			case NEW_MATCH -> uuid(notification, "matchedProfileId");
			case REPORT_DECISION -> uuid(notification, "targetProfileId");
			default -> null;
		};
	}

	static UUID applicationId(Notification notification) {
		return switch (notification.getType()) {
			case TEAM_APPLICATION_RECEIVED, TEAM_APPLICATION_WITHDRAWN ->
					uuid(notification, "applicationId");
			default -> null;
		};
	}

	static UUID invitationId(Notification notification) {
		return switch (notification.getType()) {
			case TEAM_INVITATION_ACCEPTED, TEAM_INVITATION_DECLINED ->
					uuid(notification, "invitationId");
			default -> null;
		};
	}

	static UUID teamPositionId(Notification notification) {
		return switch (notification.getType()) {
			case TEAM_APPLICATION_RECEIVED, TEAM_APPLICATION_ACCEPTED,
					TEAM_APPLICATION_DECLINED, TEAM_APPLICATION_WITHDRAWN ->
					uuid(notification, "teamPositionId");
			case TEAM_INVITATION_RECEIVED, TEAM_INVITATION_ACCEPTED,
					TEAM_INVITATION_DECLINED, TEAM_INVITATION_CANCELLED ->
					uuid(notification, "positionId");
			default -> null;
		};
	}

	static UUID locationId(Notification notification) {
		return switch (notification.getType()) {
			case LUNCH_GROUP_FORMED, LUNCH_GROUP_CANCELLED -> uuid(notification, "locationId");
			default -> null;
		};
	}

	static UUID lunchRequestId(Notification notification) {
		return notification.getType() == NotificationType.LUNCH_EXTENSION_REQUESTED
				? uuid(notification, "requestId")
				: null;
	}

	private static UUID uuid(Notification notification, String key) {
		Object value = notification.getPayload() == null
				? null
				: notification.getPayload().get(key);
		if (value instanceof UUID id) {
			return id;
		}
		if (!(value instanceof String text)) {
			return null;
		}
		try {
			return UUID.fromString(text);
		} catch (IllegalArgumentException exception) {
			return null;
		}
	}
}
