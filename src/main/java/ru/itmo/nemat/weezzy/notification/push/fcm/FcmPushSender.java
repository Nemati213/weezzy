package ru.itmo.nemat.weezzy.notification.push.fcm;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import ru.itmo.nemat.weezzy.notification.push.PushDeliveryException;
import ru.itmo.nemat.weezzy.notification.push.PushDeliveryResult;
import ru.itmo.nemat.weezzy.notification.push.PushMessage;
import ru.itmo.nemat.weezzy.notification.push.PushSender;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public class FcmPushSender implements PushSender {
	public static final String ANDROID_CHANNEL_ID = "weezzy_notifications";
	private static final Set<String> UNREGISTERED_CODES = Set.of("UNREGISTERED", "SENDER_ID_MISMATCH");

	private final RestClient restClient;
	private final FcmAccessTokenSource tokenSource;
	private final String projectId;
	private final Duration ttl;
	private final ObjectMapper objectMapper;

	public FcmPushSender(
			RestClient restClient,
			FcmAccessTokenSource tokenSource,
			String projectId,
			Duration ttl,
			ObjectMapper objectMapper
	) {
		this.restClient = restClient;
		this.tokenSource = tokenSource;
		this.projectId = projectId;
		this.ttl = ttl;
		this.objectMapper = objectMapper;
	}

	@Override
	public PushDeliveryResult send(String token, PushMessage message) {
		String body = objectMapper.writeValueAsString(Map.of("message", message(token, message)));
		Response response;
		try {
			response = restClient.post()
					.uri("/v1/projects/{projectId}/messages:send", projectId)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenSource.accessToken())
					.contentType(MediaType.APPLICATION_JSON)
					.body(body)
					.exchange((request, httpResponse) -> new Response(
							httpResponse.getStatusCode(),
							new String(httpResponse.getBody().readAllBytes(), StandardCharsets.UTF_8)
					));
		} catch (ResourceAccessException exception) {
			throw new PushDeliveryException("FCM is unreachable", exception);
		}
		return result(response);
	}

	private Map<String, Object> message(String token, PushMessage message) {
		Map<String, Object> notification = new LinkedHashMap<>();
		notification.put("title", message.title());
		if (message.body() != null) {
			notification.put("body", message.body());
		}
		return Map.of(
				"token", token,
				"notification", notification,
				"data", message.data(),
				"android", Map.of(
						"priority", "HIGH",
						"ttl", ttl.toSeconds() + "s",
						"notification", Map.of(
								"tag", message.tag(),
								"channel_id", ANDROID_CHANNEL_ID
						)
				)
		);
	}

	private PushDeliveryResult result(Response response) {
		int status = response.status().value();
		if (response.status().is2xxSuccessful()) {
			return PushDeliveryResult.DELIVERED;
		}
		String errorCode = errorCode(response.body());
		if (status == 404 || (errorCode != null && UNREGISTERED_CODES.contains(errorCode))) {
			return PushDeliveryResult.UNREGISTERED;
		}
		if (status == 400) {
			return PushDeliveryResult.REJECTED;
		}
		throw new PushDeliveryException(
				"FCM responded with %d%s".formatted(status, errorCode == null ? "" : " " + errorCode)
		);
	}

	private String errorCode(String body) {
		try {
			JsonNode error = objectMapper.readTree(body).path("error");
			for (JsonNode detail : error.path("details")) {
				String code = detail.path("errorCode").asString(null);
				if (code != null) {
					return code;
				}
			}
			return error.path("status").asString(null);
		} catch (RuntimeException exception) {
			return null;
		}
	}

	private record Response(HttpStatusCode status, String body) {
	}
}
