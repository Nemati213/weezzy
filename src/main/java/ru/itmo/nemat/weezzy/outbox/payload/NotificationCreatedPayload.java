package ru.itmo.nemat.weezzy.outbox.payload;

import jakarta.validation.constraints.NotNull;
import ru.itmo.nemat.weezzy.outbox.OutboxEventType;

import java.util.UUID;

public record NotificationCreatedPayload(
		@NotNull UUID notificationId,
		@NotNull UUID recipientUserId
) implements OutboxPayload {
	@Override
	public OutboxEventType eventType() {
		return OutboxEventType.NOTIFICATION_CREATED;
	}
}
