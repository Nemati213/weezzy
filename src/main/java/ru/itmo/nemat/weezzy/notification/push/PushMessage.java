package ru.itmo.nemat.weezzy.notification.push;

import java.util.Map;

public record PushMessage(
		String title,
		String body,
		String tag,
		Map<String, String> data
) {
}
