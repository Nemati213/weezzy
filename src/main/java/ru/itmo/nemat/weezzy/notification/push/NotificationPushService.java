package ru.itmo.nemat.weezzy.notification.push;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.nemat.weezzy.notification.Notification;
import ru.itmo.nemat.weezzy.notification.NotificationDetailsService;
import ru.itmo.nemat.weezzy.notification.NotificationRepository;
import ru.itmo.nemat.weezzy.user.AccountAccessService;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationPushService {
	private static final Logger log = LoggerFactory.getLogger(NotificationPushService.class);

	private final NotificationRepository notificationRepository;
	private final NotificationDetailsService detailsService;
	private final PushDeviceService deviceService;
	private final PushMessageFactory messageFactory;
	private final PushSender sender;
	private final AccountAccessService accountAccessService;

	@Transactional
	public void send(UUID notificationId) {
		Notification notification = notificationRepository.findById(notificationId)
				.orElse(null);
		if (notification == null
				|| notification.getReadAt() != null
				|| !accountAccessService.isAccessAllowed(notification.getRecipientUserId())) {
			return;
		}
		List<PushDevice> devices = deviceService.findDevices(notification.getRecipientUserId());
		if (devices.isEmpty()) {
			return;
		}
		Optional<PushMessage> message = messageFactory.create(
				detailsService.toResponse(notification.getRecipientUserId(), notification)
		);
		if (message.isEmpty()) {
			return;
		}

		PushDeliveryException failure = null;
		for (PushDevice device : devices) {
			try {
				PushDeliveryResult result = sender.send(device.getToken(), message.get());
				if (result == PushDeliveryResult.UNREGISTERED) {
					deviceService.removeToken(device.getToken());
				} else if (result == PushDeliveryResult.REJECTED) {
					log.warn("Push for notification {} was rejected for device {}",
							notificationId, device.getId());
				}
			} catch (PushDeliveryException exception) {
				failure = failure == null ? exception : failure;
			}
		}
		if (failure != null) {
			throw failure;
		}
	}
}
