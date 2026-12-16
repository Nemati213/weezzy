package ru.itmo.nemat.weezzy.notification.push;

public interface PushSender {
	PushDeliveryResult send(String token, PushMessage message);
}
