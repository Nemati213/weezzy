package ru.itmo.nemat.weezzy.outbox;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import ru.itmo.nemat.weezzy.notification.Notification;
import ru.itmo.nemat.weezzy.notification.NotificationProperties;
import ru.itmo.nemat.weezzy.notification.NotificationRepository;
import ru.itmo.nemat.weezzy.notification.NotificationType;
import ru.itmo.nemat.weezzy.outbox.worker.OutboxEventClaimService;
import ru.itmo.nemat.weezzy.outbox.worker.OutboxEventProcessor;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser.TestProfile;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
class NotificationPairDeduplicationTests {
	private static final DockerImageName POSTGRES_IMAGE =
			DockerImageName.parse("pgvector/pgvector:pg17")
					.asCompatibleSubstituteFor("postgres");
	private static final String WORKER_ID = "notification-dedup-test";

	@Container
	static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(POSTGRES_IMAGE)
			.withDatabaseName("weezzy")
			.withUsername("weezzy")
			.withPassword("weezzy_dev_password");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private OutboxEventRepository eventRepository;

	@Autowired
	private NotificationRepository notificationRepository;

	@Autowired
	private OutboxEventClaimService claimService;

	@Autowired
	private OutboxEventProcessor processor;

	@Autowired
	private NotificationProperties notificationProperties;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@DynamicPropertySource
	static void postgresProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@BeforeEach
	void clearOutboxAndNotifications() {
		notificationRepository.deleteAll();
		eventRepository.deleteAll();
	}

	@Test
	void defaultWindowIsFifteenDays() {
		assertThat(notificationProperties.pairDedupWindow()).isEqualTo(Duration.ofDays(15));
	}

	@Test
	void likeAfterRemovingDeliveredLikeDoesNotNotifyAgain() throws Exception {
		TestProfile source = createProfile("Dedup Remove Source");
		TestProfile target = createProfile("Dedup Remove Target");
		vote(source, target, "LIKE");
		processPending();

		removeVote(source, target);
		vote(source, target, "LIKE");
		processPending();

		assertThat(events(OutboxEventType.PROFILE_LIKED)).hasSize(2)
				.allMatch(event -> event.getStatus() == OutboxEventStatus.PROCESSED);
		assertThat(notifications(target, NotificationType.NEW_LIKE)).hasSize(1);
	}

	@Test
	void likePassLikeNotifiesOnce() throws Exception {
		TestProfile source = createProfile("Dedup Toggle Source");
		TestProfile target = createProfile("Dedup Toggle Target");
		vote(source, target, "LIKE");
		processPending();

		vote(source, target, "PASS");
		vote(source, target, "LIKE");
		processPending();

		assertThat(events(OutboxEventType.PROFILE_LIKED)).hasSize(2);
		assertThat(notifications(target, NotificationType.NEW_LIKE)).hasSize(1);
	}

	@Test
	void likeAfterSuppressedFirstNotificationNotifies() throws Exception {
		TestProfile source = createProfile("Dedup Cut Source");
		TestProfile target = createProfile("Dedup Cut Target");
		vote(source, target, "LIKE");
		removeVote(source, target);
		processPending();
		assertThat(notifications(target, NotificationType.NEW_LIKE)).isEmpty();

		vote(source, target, "LIKE");
		processPending();

		List<Notification> notifications = notifications(target, NotificationType.NEW_LIKE);
		assertThat(notifications).hasSize(1);
		assertThat(String.valueOf(notifications.getFirst().getPayload().get("sourceProfileId")))
				.isEqualTo(source.id());
	}

	@Test
	void likeNotifiesAgainOnlyAfterWindow() throws Exception {
		TestProfile source = createProfile("Dedup Window Source");
		TestProfile target = createProfile("Dedup Window Target");
		vote(source, target, "LIKE");
		processPending();

		backdateNotifications(target, Duration.ofDays(15).minusMinutes(1));
		removeVote(source, target);
		vote(source, target, "LIKE");
		processPending();
		assertThat(notifications(target, NotificationType.NEW_LIKE)).hasSize(1);

		backdateNotifications(target, Duration.ofDays(15).plusMinutes(1));
		removeVote(source, target);
		vote(source, target, "LIKE");
		processPending();
		assertThat(notifications(target, NotificationType.NEW_LIKE)).hasSize(2);
	}

	@Test
	void deduplicationIsPerPair() throws Exception {
		TestProfile first = createProfile("Dedup Pair First");
		TestProfile second = createProfile("Dedup Pair Second");
		TestProfile target = createProfile("Dedup Pair Target");

		vote(first, target, "LIKE");
		vote(second, target, "LIKE");
		vote(target, first, "LIKE");
		processPending();

		assertThat(notifications(target, NotificationType.NEW_LIKE)).hasSize(2);
		assertThat(notifications(target, NotificationType.NEW_MATCH)).hasSize(1);
		assertThat(notifications(first, NotificationType.NEW_MATCH)).hasSize(1);
	}

	@Test
	void recreatedMatchDoesNotNotifyAgain() throws Exception {
		TestProfile first = createProfile("Dedup Match First");
		TestProfile second = createProfile("Dedup Match Second");
		vote(first, second, "LIKE");
		vote(second, first, "LIKE");
		processPending();

		removeVote(first, second);
		vote(first, second, "LIKE");
		processPending();

		assertThat(events(OutboxEventType.MATCH_CREATED)).hasSize(2)
				.allMatch(event -> event.getStatus() == OutboxEventStatus.PROCESSED);
		assertThat(notifications(first, NotificationType.NEW_MATCH)).hasSize(1);
		assertThat(notifications(second, NotificationType.NEW_MATCH)).hasSize(1);
		assertThat(notifications(second, NotificationType.NEW_LIKE)).hasSize(1);
	}

	@Test
	void concurrentEventsForSamePairCreateOneNotification() throws Exception {
		TestProfile source = createProfile("Dedup Concurrent Source");
		TestProfile target = createProfile("Dedup Concurrent Target");
		vote(source, target, "LIKE");
		vote(source, target, "PASS");
		vote(source, target, "LIKE");
		LocalDateTime now = LocalDateTime.now().plusMinutes(1);
		List<UUID> eventIds = events(OutboxEventType.PROFILE_LIKED).stream()
				.map(OutboxEvent::getId)
				.toList();
		assertThat(eventIds).hasSize(2);
		assertThat(claimService.claimBatch(WORKER_ID, 100, now)).containsAll(eventIds);

		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			List<Future<?>> futures = eventIds.stream()
					.<Future<?>>map(eventId -> executor.submit(() -> {
						start.await();
						processor.process(eventId, WORKER_ID, now);
						return null;
					}))
					.toList();
			start.countDown();
			for (Future<?> future : futures) {
				future.get(30, TimeUnit.SECONDS);
			}
		} finally {
			executor.shutdownNow();
		}

		assertThat(events(OutboxEventType.PROFILE_LIKED))
				.allMatch(event -> event.getStatus() == OutboxEventStatus.PROCESSED);
		assertThat(notifications(target, NotificationType.NEW_LIKE)).hasSize(1);
	}

	private void processPending() {
		LocalDateTime now = LocalDateTime.now().plusMinutes(1);
		claimService.claimBatch(WORKER_ID, 100, now)
				.forEach(eventId -> processor.process(eventId, WORKER_ID, now));
	}

	private List<OutboxEvent> events(OutboxEventType eventType) {
		return eventRepository.findAll().stream()
				.filter(event -> event.getEventType() == eventType)
				.toList();
	}

	private List<Notification> notifications(TestProfile recipient, NotificationType type) {
		UUID recipientUserId = UUID.fromString(recipient.owner().userId());
		return notificationRepository.findAll().stream()
				.filter(notification -> recipientUserId.equals(notification.getRecipientUserId()))
				.filter(notification -> notification.getType() == type)
				.toList();
	}

	private void backdateNotifications(TestProfile recipient, Duration age) {
		jdbcTemplate.update(
				"UPDATE notifications SET created_at = ? WHERE recipient_user_id = ?",
				LocalDateTime.now().minus(age),
				UUID.fromString(recipient.owner().userId())
		);
	}

	private TestProfile createProfile(String displayName) throws Exception {
		return AuthenticatedTestUser.register(mockMvc, objectMapper).createProfile(displayName);
	}

	private void vote(TestProfile source, TestProfile target, String action) throws Exception {
		mockMvc.perform(source.owner().authorize(post("/api/votes/" + target.id()))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "action": "%s"
								}
								""".formatted(action)))
				.andExpect(status().isOk());
	}

	private void removeVote(TestProfile source, TestProfile target) throws Exception {
		mockMvc.perform(source.owner().authorize(delete("/api/votes/" + target.id())))
				.andExpect(status().isNoContent());
	}
}
