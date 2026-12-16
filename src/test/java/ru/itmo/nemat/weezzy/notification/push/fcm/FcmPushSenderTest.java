package ru.itmo.nemat.weezzy.notification.push.fcm;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import ru.itmo.nemat.weezzy.notification.push.PushDeliveryException;
import ru.itmo.nemat.weezzy.notification.push.PushDeliveryResult;
import ru.itmo.nemat.weezzy.notification.push.PushMessage;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class FcmPushSenderTest {
	private static final String URL = "https://fcm.test/v1/projects/weezzy-test/messages:send";
	private static final PushMessage MESSAGE = new PushMessage(
			"Новый лайк",
			"Anna",
			"n1",
			Map.of("notificationId", "n1", "type", "NEW_LIKE")
	);

	private MockRestServiceServer server;
	private FcmPushSender sender;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder().baseUrl("https://fcm.test");
		server = MockRestServiceServer.bindTo(builder).build();
		sender = new FcmPushSender(
				builder.build(),
				() -> "access-token",
				"weezzy-test",
				Duration.ofDays(1),
				JsonMapper.builder().build()
		);
	}

	@Test
	void sendsHighPriorityMessageWithTagAndData() {
		server.expect(requestTo(URL))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("Authorization", "Bearer access-token"))
				.andExpect(jsonPath("$.message.token").value("device-1"))
				.andExpect(jsonPath("$.message.notification.title").value("Новый лайк"))
				.andExpect(jsonPath("$.message.notification.body").value("Anna"))
				.andExpect(jsonPath("$.message.data.notificationId").value("n1"))
				.andExpect(jsonPath("$.message.data.type").value("NEW_LIKE"))
				.andExpect(jsonPath("$.message.android.priority").value("HIGH"))
				.andExpect(jsonPath("$.message.android.ttl").value("86400s"))
				.andExpect(jsonPath("$.message.android.notification.tag").value("n1"))
				.andExpect(jsonPath("$.message.android.notification.channel_id")
						.value(FcmPushSender.ANDROID_CHANNEL_ID))
				.andRespond(withSuccess("{\"name\":\"projects/weezzy-test/messages/1\"}",
						MediaType.APPLICATION_JSON));

		assertThat(sender.send("device-1", MESSAGE)).isEqualTo(PushDeliveryResult.DELIVERED);
		server.verify();
	}

	@Test
	void messageWithoutBodyOmitsIt() {
		server.expect(requestTo(URL))
				.andExpect(jsonPath("$.message.notification.title").value("Отклик отозван"))
				.andExpect(jsonPath("$.message.notification.body").doesNotExist())
				.andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

		PushMessage message = new PushMessage("Отклик отозван", null, "n2", Map.of());

		assertThat(sender.send("device-1", message)).isEqualTo(PushDeliveryResult.DELIVERED);
		server.verify();
	}

	@Test
	void unregisteredAndForeignTokensAreReported() {
		respond(HttpStatus.NOT_FOUND, error(404, "NOT_FOUND", "UNREGISTERED"));
		respond(HttpStatus.FORBIDDEN, error(403, "PERMISSION_DENIED", "SENDER_ID_MISMATCH"));
		respond(HttpStatus.BAD_REQUEST, error(400, "INVALID_ARGUMENT", "UNREGISTERED"));

		assertThat(sender.send("device-1", MESSAGE)).isEqualTo(PushDeliveryResult.UNREGISTERED);
		assertThat(sender.send("device-1", MESSAGE)).isEqualTo(PushDeliveryResult.UNREGISTERED);
		assertThat(sender.send("device-1", MESSAGE)).isEqualTo(PushDeliveryResult.UNREGISTERED);
		server.verify();
	}

	@Test
	void invalidMessageIsRejectedWithoutRetry() {
		respond(HttpStatus.BAD_REQUEST, error(400, "INVALID_ARGUMENT", "INVALID_ARGUMENT"));

		assertThat(sender.send("device-1", MESSAGE)).isEqualTo(PushDeliveryResult.REJECTED);
		server.verify();
	}

	@Test
	void temporaryAndAuthorizationFailuresAreRetried() {
		respond(HttpStatus.SERVICE_UNAVAILABLE, error(503, "UNAVAILABLE", "UNAVAILABLE"));
		respond(HttpStatus.TOO_MANY_REQUESTS, error(429, "RESOURCE_EXHAUSTED", "QUOTA_EXCEEDED"));
		respond(HttpStatus.UNAUTHORIZED, "not json");

		assertThatThrownBy(() -> sender.send("device-1", MESSAGE))
				.isInstanceOf(PushDeliveryException.class)
				.hasMessage("FCM responded with 503 UNAVAILABLE");
		assertThatThrownBy(() -> sender.send("device-1", MESSAGE))
				.isInstanceOf(PushDeliveryException.class)
				.hasMessage("FCM responded with 429 QUOTA_EXCEEDED");
		assertThatThrownBy(() -> sender.send("device-1", MESSAGE))
				.isInstanceOf(PushDeliveryException.class)
				.hasMessage("FCM responded with 401");
		server.verify();
	}

	private void respond(HttpStatus status, String body) {
		server.expect(requestTo(URL))
				.andRespond(withStatus(status).contentType(MediaType.APPLICATION_JSON).body(body));
	}

	private static String error(int code, String status, String errorCode) {
		return """
				{"error":{"code":%d,"message":"error","status":"%s","details":[
				{"@type":"type.googleapis.com/google.firebase.fcm.v1.FcmError","errorCode":"%s"}]}}
				""".formatted(code, status, errorCode);
	}
}
