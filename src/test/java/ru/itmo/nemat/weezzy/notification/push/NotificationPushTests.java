package ru.itmo.nemat.weezzy.notification.push;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import ru.itmo.nemat.weezzy.connection.block.ProfileBlockService;
import ru.itmo.nemat.weezzy.moderation.sanction.AccountSanction;
import ru.itmo.nemat.weezzy.moderation.sanction.AccountSanctionRepository;
import ru.itmo.nemat.weezzy.moderation.sanction.AccountSanctionType;
import ru.itmo.nemat.weezzy.notification.Notification;
import ru.itmo.nemat.weezzy.notification.NotificationService;
import ru.itmo.nemat.weezzy.notification.NotificationType;
import ru.itmo.nemat.weezzy.outbox.OutboxEvent;
import ru.itmo.nemat.weezzy.outbox.OutboxEventRepository;
import ru.itmo.nemat.weezzy.outbox.OutboxEventStatus;
import ru.itmo.nemat.weezzy.outbox.OutboxEventType;
import ru.itmo.nemat.weezzy.outbox.worker.OutboxEventClaimService;
import ru.itmo.nemat.weezzy.outbox.worker.OutboxEventProcessor;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser.TestProfile;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.itmo.nemat.weezzy.support.ProfilePhotoTestData.insertReadyPhoto;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
class NotificationPushTests {
	private static final String DEVICES = "/api/devices/me";
	private static final String WORKER_ID = "push-test-worker";

	@Container
	static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
			DockerImageName.parse("pgvector/pgvector:pg17")
					.asCompatibleSubstituteFor("postgres"));

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PushDeviceService devices;
	@Autowired
	private NotificationService notifications;
	@Autowired
	private OutboxEventRepository events;
	@Autowired
	private OutboxEventClaimService claimService;
	@Autowired
	private OutboxEventProcessor processor;
	@Autowired
	private ProfileBlockService blocks;
	@Autowired
	private AccountSanctionRepository sanctions;

	@MockitoBean
	private PushSender sender;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@BeforeEach
	void setUp() {
		reset(sender);
		when(sender.send(any(), any())).thenReturn(PushDeliveryResult.DELIVERED);
	}

	@Test
	void registeringIsIdempotentAndUnregisterRemovesOnlyOwnToken() throws Exception {
		TestProfile owner = profile("Owner");
		TestProfile other = profile("Other");
		String token = token();

		register(owner, token, "ANDROID").andExpect(status().isNoContent());
		register(owner, token, "IOS").andExpect(status().isNoContent());

		List<PushDevice> registered = devices.findDevices(userId(owner));
		assertThat(registered).singleElement().satisfies(device -> {
			assertThat(device.getToken()).isEqualTo(token);
			assertThat(device.getPlatform()).isEqualTo(PushPlatform.IOS);
		});

		unregister(other, token).andExpect(status().isNoContent());
		assertThat(devices.findDevices(userId(owner))).hasSize(1);

		unregister(owner, token).andExpect(status().isNoContent());
		unregister(owner, token).andExpect(status().isNoContent());
		assertThat(devices.findDevices(userId(owner))).isEmpty();
	}

	@Test
	void tokenMovesToUserWhoRegisteredItLast() throws Exception {
		TestProfile first = profile("First");
		TestProfile second = profile("Second");
		String token = token();

		register(first, token, "ANDROID").andExpect(status().isNoContent());
		register(second, token, "ANDROID").andExpect(status().isNoContent());

		assertThat(devices.findDevices(userId(first))).isEmpty();
		assertThat(devices.findDevices(userId(second))).extracting(PushDevice::getToken)
				.containsExactly(token);
	}

	@Test
	void requestsAreValidatedAndRequireAuthentication() throws Exception {
		TestProfile owner = profile("Owner");

		register(owner, "", "ANDROID").andExpect(status().isBadRequest());
		register(owner, "x".repeat(1025), "ANDROID").andExpect(status().isBadRequest());
		register(owner, token(), "WEB").andExpect(status().isBadRequest());
		mockMvc.perform(owner.owner().authorize(post(DEVICES))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"token\":\"%s\"}".formatted(token())))
				.andExpect(status().isBadRequest());
		unregister(owner, " ").andExpect(status().isBadRequest());

		mockMvc.perform(post(DEVICES).contentType(MediaType.APPLICATION_JSON)
						.content(body(token(), "ANDROID")))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete(DEVICES).contentType(MediaType.APPLICATION_JSON)
						.content("{\"token\":\"%s\"}".formatted(token())))
				.andExpect(status().isUnauthorized());
		assertThat(devices.findDevices(userId(owner))).isEmpty();
	}

	@Test
	void oldestDevicesAreDroppedAboveLimit() throws Exception {
		TestProfile owner = profile("Owner");
		String oldest = token();
		register(owner, oldest, "ANDROID").andExpect(status().isNoContent());
		jdbc.update(
				"UPDATE push_devices SET updated_at = updated_at - INTERVAL '1 day' WHERE token = ?",
				oldest
		);
		for (int index = 0; index < 10; index++) {
			register(owner, token(), "ANDROID").andExpect(status().isNoContent());
		}

		List<PushDevice> registered = devices.findDevices(userId(owner));
		assertThat(registered).hasSize(10);
		assertThat(registered).extracting(PushDevice::getToken).doesNotContain(oldest);
	}

	@Test
	void logoutEverywhereAndAccountDeletionRemoveDevices() throws Exception {
		TestProfile loggedOut = profile("Logged out");
		register(loggedOut, token(), "ANDROID").andExpect(status().isNoContent());
		mockMvc.perform(loggedOut.owner().authorize(post("/api/auth/logout-all")))
				.andExpect(status().isNoContent());
		assertThat(devices.findDevices(userId(loggedOut))).isEmpty();

		TestProfile deleted = profile("Deleted");
		register(deleted, token(), "ANDROID").andExpect(status().isNoContent());
		mockMvc.perform(deleted.owner().authorize(delete("/api/users/me"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"currentPassword\":\"password123\"}"))
				.andExpect(status().is2xxSuccessful());
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM push_devices WHERE user_id = ?",
				Long.class,
				userId(deleted)
		)).isZero();
	}

	@Test
	void newNotificationIsPushedToEveryDeviceWithCardText() throws Exception {
		TestProfile recipient = profile("Recipient");
		TestProfile liker = profile("Anna");
		insertReadyPhoto(jdbc, profileId(liker));
		String phone = token();
		String tablet = token();
		register(recipient, phone, "ANDROID").andExpect(status().isNoContent());
		register(recipient, tablet, "IOS").andExpect(status().isNoContent());

		Notification like = notify(recipient, NotificationType.NEW_LIKE,
				Map.of("sourceProfileId", liker.id()));
		OutboxEvent event = pushEvent(like);
		assertThat(event.getPayload()).containsEntry("notificationId", like.getId().toString())
				.containsEntry("recipientUserId", recipient.owner().userId());

		process(event);

		PushMessage expected = new PushMessage(
				"Новый лайк",
				"Anna",
				like.getId().toString(),
				Map.of("notificationId", like.getId().toString(), "type", "NEW_LIKE")
		);
		verify(sender).send(phone, expected);
		verify(sender).send(tablet, expected);
		assertThat(events.findById(event.getId()).orElseThrow().getStatus())
				.isEqualTo(OutboxEventStatus.PROCESSED);
	}

	@Test
	void sanctionNotificationsDoNotCreatePushEvents() throws Exception {
		TestProfile recipient = profile("Recipient");
		Notification sanction = notify(recipient, NotificationType.ADMIN_SANCTION,
				Map.of("type", "PERMANENT_BAN"));
		Notification revoked = notify(recipient, NotificationType.ADMIN_SANCTION_REVOKED,
				Map.of("revocationReason", "Mistake"));

		assertThat(findPushEvent(sanction)).isEmpty();
		assertThat(findPushEvent(revoked)).isEmpty();
	}

	@Test
	void unregisteredTokenIsRemovedWhileOtherDevicesReceivePush() throws Exception {
		TestProfile recipient = profile("Recipient");
		String stale = token();
		String fresh = token();
		register(recipient, stale, "ANDROID").andExpect(status().isNoContent());
		register(recipient, fresh, "ANDROID").andExpect(status().isNoContent());
		when(sender.send(eq(stale), any())).thenReturn(PushDeliveryResult.UNREGISTERED);
		when(sender.send(eq(fresh), any())).thenReturn(PushDeliveryResult.REJECTED);

		process(pushEvent(teamNotification(recipient)));

		assertThat(devices.findDevices(userId(recipient))).extracting(PushDevice::getToken)
				.containsExactly(fresh);
		verify(sender).send(eq(fresh), any());
	}

	@Test
	void temporaryFailureIsRetriedAfterOtherDevicesWereTried() throws Exception {
		TestProfile recipient = profile("Recipient");
		String failing = token();
		String working = token();
		register(recipient, failing, "ANDROID").andExpect(status().isNoContent());
		register(recipient, working, "ANDROID").andExpect(status().isNoContent());
		when(sender.send(eq(failing), any()))
				.thenThrow(new PushDeliveryException("FCM responded with 503"));
		OutboxEvent event = pushEvent(teamNotification(recipient));
		LocalDateTime now = LocalDateTime.now().plusMinutes(1);
		assertThat(claimService.claimBatch(WORKER_ID, 500, now)).contains(event.getId());

		assertThatThrownBy(() -> processor.process(event.getId(), WORKER_ID, now))
				.isInstanceOf(PushDeliveryException.class);
		processor.recordFailure(event.getId(), WORKER_ID,
				new PushDeliveryException("FCM responded with 503"), now);

		verify(sender).send(eq(working), any());
		OutboxEvent retried = events.findById(event.getId()).orElseThrow();
		assertThat(retried.getStatus()).isEqualTo(OutboxEventStatus.PENDING);
		assertThat(retried.getAttemptCount()).isEqualTo(1);
		assertThat(retried.getLastError()).contains("FCM responded with 503");
		assertThat(devices.findDevices(userId(recipient))).hasSize(2);
	}

	@Test
	void pushIsSkippedWhenItWouldNotReachOrIsNoLongerUseful() throws Exception {
		TestProfile withoutDevices = profile("Without devices");
		process(pushEvent(teamNotification(withoutDevices)));

		TestProfile reader = profile("Reader");
		register(reader, token(), "ANDROID").andExpect(status().isNoContent());
		Notification read = teamNotification(reader);
		notifications.markAsRead(userId(reader), read.getId());
		process(pushEvent(read));

		TestProfile banned = profile("Banned");
		register(banned, token(), "ANDROID").andExpect(status().isNoContent());
		Notification beforeBan = teamNotification(banned);
		restrict(banned);
		process(pushEvent(beforeBan));

		TestProfile liked = profile("Liked");
		TestProfile liker = profile("Liker");
		register(liked, token(), "ANDROID").andExpect(status().isNoContent());
		Notification like = notify(liked, NotificationType.NEW_LIKE,
				Map.of("sourceProfileId", liker.id()));
		blocks.block(profileId(liker), profileId(liked));
		process(pushEvent(like));

		verify(sender, never()).send(any(), any());
	}

	private Notification teamNotification(TestProfile recipient) {
		return notify(recipient, NotificationType.TEAM_APPLICATION_ACCEPTED,
				Map.of("teamPositionId", UUID.randomUUID().toString()));
	}

	private Notification notify(
			TestProfile recipient,
			NotificationType type,
			Map<String, Object> payload
	) {
		return notifications.createIfAbsent(userId(recipient), type, payload, UUID.randomUUID());
	}

	private Optional<OutboxEvent> findPushEvent(Notification notification) {
		return events.findAll().stream()
				.filter(event -> event.getEventType() == OutboxEventType.NOTIFICATION_CREATED)
				.filter(event -> notification.getId().toString()
						.equals(event.getPayload().get("notificationId")))
				.findFirst();
	}

	private OutboxEvent pushEvent(Notification notification) {
		return findPushEvent(notification).orElseThrow();
	}

	private void process(OutboxEvent event) {
		LocalDateTime now = LocalDateTime.now().plusMinutes(1);
		assertThat(claimService.claimBatch(WORKER_ID, 500, now)).contains(event.getId());
		processor.process(event.getId(), WORKER_ID, now);
	}

	private void restrict(TestProfile profile) {
		AccountSanction sanction = new AccountSanction();
		sanction.setTargetUserId(userId(profile));
		sanction.setTargetProfileId(profileId(profile));
		sanction.setType(AccountSanctionType.PERMANENT_BAN);
		sanction.setReason("Test");
		sanction.setCreatedByUserId(userId(profile));
		sanctions.saveAndFlush(sanction);
	}

	private ResultActions register(
			TestProfile profile,
			String token,
			String platform
	) throws Exception {
		return mockMvc.perform(json(profile, post(DEVICES), body(token, platform)));
	}

	private ResultActions unregister(
			TestProfile profile,
			String token
	) throws Exception {
		return mockMvc.perform(json(profile, delete(DEVICES),
				"{\"token\":\"%s\"}".formatted(token)));
	}

	private MockHttpServletRequestBuilder json(
			TestProfile profile,
			MockHttpServletRequestBuilder request,
			String content
	) {
		return profile.owner().authorize(request)
				.contentType(MediaType.APPLICATION_JSON)
				.content(content);
	}

	private static String body(String token, String platform) {
		return "{\"token\":\"%s\",\"platform\":\"%s\"}".formatted(token, platform);
	}

	private static String token() {
		return "fcm-" + UUID.randomUUID();
	}

	private TestProfile profile(String displayName) throws Exception {
		return AuthenticatedTestUser.register(mockMvc, objectMapper).createProfile(displayName);
	}

	private static UUID userId(TestProfile profile) {
		return UUID.fromString(profile.owner().userId());
	}

	private static UUID profileId(TestProfile profile) {
		return UUID.fromString(profile.id());
	}
}
