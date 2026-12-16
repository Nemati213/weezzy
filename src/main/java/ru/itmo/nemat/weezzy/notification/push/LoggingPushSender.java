package ru.itmo.nemat.weezzy.notification.push;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LoggingPushSender implements PushSender {
	private static final Logger log = LoggerFactory.getLogger(LoggingPushSender.class);

	@Override
	public PushDeliveryResult send(String token, PushMessage message) {
		log.info(
				"Local push to device {}…: title={}, body={}, data={}",
				token.substring(0, Math.min(8, token.length())),
				message.title(),
				message.body(),
				message.data()
		);
		return PushDeliveryResult.DELIVERED;
	}
}
