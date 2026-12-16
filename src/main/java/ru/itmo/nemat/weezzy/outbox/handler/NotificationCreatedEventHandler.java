package ru.itmo.nemat.weezzy.outbox.handler;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ru.itmo.nemat.weezzy.notification.push.NotificationPushService;
import ru.itmo.nemat.weezzy.outbox.OutboxEvent;
import ru.itmo.nemat.weezzy.outbox.OutboxEventType;
import ru.itmo.nemat.weezzy.outbox.payload.NotificationCreatedPayload;

@Component
@RequiredArgsConstructor
public class NotificationCreatedEventHandler implements OutboxEventHandler {
	private final OutboxPayloadMapper payloadMapper;
	private final NotificationPushService pushService;

	@Override
	public OutboxEventType supportedType() {
		return OutboxEventType.NOTIFICATION_CREATED;
	}

	@Override
	public void handle(OutboxEvent event) {
		NotificationCreatedPayload payload = payloadMapper.read(
				event,
				NotificationCreatedPayload.class
		);
		pushService.send(payload.notificationId());
	}
}
