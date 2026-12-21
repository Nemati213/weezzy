package ru.itmo.nemat.weezzy.recommendation.cleanup;

import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import ru.itmo.nemat.weezzy.recommendation.impression.ProfileRecommendationSessionImpressionService;
import ru.itmo.nemat.weezzy.recommendation.page.ProfileRecommendationPageService;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationEntryRepository;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionNotFoundException;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionService;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

@Testcontainers
@SpringBootTest(properties = {
		"app.lunch.matching.enabled=false", "app.lunch.lifecycle.enabled=false",
		"spring.jpa.open-in-view=false",
		"app.recommendation.cleanup.batch-size=2",
		"app.recommendation.cleanup.max-batches-per-run=2"
})
class ProfileRecommendationCleanupIntegrationTests {
	private static final String METRICS = "weezzy.recommendation.cleanup.";

	@Container
	static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
			DockerImageName.parse("pgvector/pgvector:pg17")
					.asCompatibleSubstituteFor("postgres"));

	@Autowired
	private ProfileRecommendationCleanupBatchService batches;
	@Autowired
	private ProfileRecommendationCleanupService service;
	@Autowired
	private ProfileRecommendationSessionService sessions;
	@Autowired
	private ProfileRecommendationPageService pages;
	@Autowired
	private ProfileRecommendationSessionImpressionService impressions;
	@Autowired
	private ProfileRecommendationEntryRepository entries;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PlatformTransactionManager transactions;
	@Autowired
	private MeterRegistry metrics;
	@MockitoSpyBean
	private ProfileRecommendationCleanupRepository repository;
	@MockitoBean
	private Clock clock;

	private LocalDateTime now;
	private UUID viewer;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@BeforeEach
	void setUp() {
		now = LocalDateTime.now().withNano(0);
		setTime(now);
		jdbc.update("DELETE FROM profile_recommendation_sessions");
		jdbc.update("DELETE FROM profile_recommendation_impressions");
		viewer = profile();
	}

	@Test
	void exactExpiryDeletesSessionButExactRetentionKeepsHistory() {
		UUID expired = session(now, 1);
		UUID active = session(now.plusNanos(1000), 1);
		UUID old = shown(now.minusDays(7).minusNanos(1000));
		UUID exact = shown(now.minusDays(7));
		UUID recent = shown(now.minusDays(1));

		assertThat(batch(10)).isEqualTo(result(1, 1, 1));

		assertThat(exists(expired)).isFalse();
		assertThat(exists(active)).isTrue();
		assertThat(history()).containsExactlyInAnyOrder(exact, recent).doesNotContain(old);
		assertThat(batch(10).isEmpty()).isTrue();
	}

	@Test
	void cleanupNeverShortensCooldownOfNewSessions() {
		UUID skill = UUID.randomUUID();
		jdbc.update("INSERT INTO skills (id, name, created_at) VALUES (?, ?, ?)",
				skill, skill.toString(), now);
		UUID person = profile();
		for (UUID id : List.of(viewer, person)) {
			jdbc.update("""
					INSERT INTO profile_skills (profile_id, skill_id, created_at)
					VALUES (?, ?, ?)
					""", id, skill, now);
		}
		UUID first = create();
		pages.findForProfile(viewer, first, null);
		impressions.recordForProfile(viewer, first,
				List.of(entries.findWindow(first, 0, 1).getFirst().getId()));

		setTime(now.plusDays(7));
		service.cleanup();
		assertThat(history()).containsExactly(person);
		assertThat(entryCount(create())).isZero();

		setTime(now.plusDays(7).plusNanos(1000));
		service.cleanup();
		assertThat(history()).isEmpty();
		assertThat(entryCount(create())).isEqualTo(1);
	}

	@Test
	void largeSessionIsRemovedOverBoundedBatches() {
		UUID expired = session(now.minusMinutes(1), 7);

		assertThat(batch(2)).isEqualTo(result(0, 2, 0));
		assertThat(entryCount(expired)).isEqualTo(5);
		assertThatThrownBy(() -> pages.findForProfile(viewer, expired, null))
				.isInstanceOf(ProfileRecommendationSessionNotFoundException.class);
		assertThat(batch(2)).isEqualTo(result(0, 2, 0));
		assertThat(batch(2)).isEqualTo(result(0, 2, 0));
		assertThat(batch(2)).isEqualTo(result(1, 1, 0));

		assertThat(exists(expired)).isFalse();
	}

	@Test
	void runStopsAtConfiguredBudgetAndNextRunFinishes() {
		UUID expired = session(now.minusMinutes(1), 7);
		for (int index = 0; index < 7; index++) {
			shown(now.minusDays(8));
		}

		assertThat(service.cleanup()).isEqualTo(result(0, 4, 4));
		assertThat(entryCount(expired)).isEqualTo(3);
		assertThat(service.cleanup()).isEqualTo(result(1, 3, 3));
		assertThat(service.cleanup().isEmpty()).isTrue();
	}

	@Test
	void emptyExpiredSessionsAreLimitedAndActiveMarksSurvive() {
		for (int index = 0; index < 3; index++) {
			session(now.minusSeconds(1), 0);
		}
		UUID active = session(now.plusHours(1), 1);
		jdbc.update("""
				UPDATE profile_recommendation_entries
				SET first_delivered_at = ?, first_shown_at = ? WHERE session_id = ?
				""", now.minusMinutes(1), now, active);

		assertThat(batch(2)).isEqualTo(result(2, 0, 0));
		assertThat(batch(2)).isEqualTo(result(1, 0, 0));

		var entry = entries.findWindow(active, 0, 1).getFirst();
		assertThat(entry.getFirstDeliveredAt()).isEqualTo(now.minusMinutes(1));
		assertThat(entry.getFirstShownAt()).isEqualTo(now);
	}

	@Test
	void deletingExpiredSessionKeepsRecentHistoryAndDeletedTargets() {
		UUID expired = session(now, 2);
		var window = entries.findWindow(expired, 0, 2);
		UUID recent = window.getFirst().getTargetProfileId();
		impression(recent, now.minusDays(2));
		jdbc.update("DELETE FROM profiles WHERE id = ?",
				window.getLast().getTargetProfileId());

		assertThat(batch(10)).isEqualTo(result(1, 2, 0));

		assertThat(history()).containsExactly(recent);
	}

	@Test
	void skipsSessionHeldByPageReadEvenIfItExpiresDuringRead() throws Exception {
		UUID session = session(now.minusSeconds(1), 1);
		setTime(now.minusMinutes(1));

		var skipped = whileLocked(() -> {
			pages.findForProfile(viewer, session, null);
			setTime(now);
		}, () -> batch(10));

		assertThat(skipped.isEmpty()).isTrue();
		assertThat(entryCount(session)).isEqualTo(1);
		assertThat(batch(10)).isEqualTo(result(1, 1, 0));
	}

	@Test
	void lockedEntryKeepsItsSessionWithoutBlockingOthers() throws Exception {
		UUID session = session(now, 2);
		UUID locked = entries.findWindow(session, 0, 1).getFirst().getId();

		var partial = whileLocked(() -> jdbc.queryForObject("""
				SELECT id FROM profile_recommendation_entries WHERE id = ? FOR UPDATE
				""", UUID.class, locked), () -> batch(10));

		assertThat(partial).isEqualTo(result(0, 1, 0));
		assertThat(exists(session)).isTrue();
		assertThat(batch(10)).isEqualTo(result(1, 1, 0));
	}

	@Test
	void historyRefreshedByConcurrentImpressionSurvives() throws Exception {
		UUID person = shown(now.minusDays(8));

		var skipped = whileLocked(() -> impression(person, now), () -> batch(10));

		assertThat(skipped.isEmpty()).isTrue();
		assertThat(batch(10).isEmpty()).isTrue();
		assertThat(history()).containsExactly(person);
	}

	@Test
	void twoWorkersDoNotDeleteSameRowsTwice() throws Exception {
		for (int index = 0; index < 6; index++) {
			session(now, 0);
			shown(now.minusDays(8));
		}
		try (var executor = Executors.newFixedThreadPool(2)) {
			CountDownLatch start = new CountDownLatch(1);
			Callable<ProfileRecommendationCleanupResult> work = () -> {
				assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
				return batch(3);
			};
			var first = executor.submit(work);
			var second = executor.submit(work);
			start.countDown();

			var total = first.get(10, TimeUnit.SECONDS).plus(second.get(10, TimeUnit.SECONDS));
			total = total.plus(batch(10));
			assertThat(total).isEqualTo(result(6, 0, 6));
		}
	}

	@Test
	void secondWorkerTakesOtherSessionsWhileFirstHoldsLocks() throws Exception {
		session(now, 1);
		session(now, 1);

		var other = whileLocked(
				() -> assertThat(repository.lockExpiredSessions(now, 1)).hasSize(1),
				() -> batch(1)
		);

		assertThat(other).isEqualTo(result(1, 1, 0));
		assertThat(batch(1)).isEqualTo(result(1, 1, 0));
	}

	@Test
	void laterBatchFailureRollsBackOnlyItselfAndKeepsMetrics() {
		session(now, 2);
		session(now, 2);
		for (int index = 0; index < 4; index++) {
			shown(now.minusDays(8));
		}
		double deleted = counter("deleted", "kind", "entry");
		double failures = counter("runs", "outcome", "failure");
		AtomicInteger calls = new AtomicInteger();
		doAnswer(invocation -> {
			if (calls.incrementAndGet() == 2) {
				throw new TransientDataAccessResourceException("second batch failed");
			}
			return invocation.callRealMethod();
		}).when(AopTestUtils
						.<ProfileRecommendationCleanupRepository>getUltimateTargetObject(repository))
				.deleteOldImpressions(any(), anyInt());

		assertThatThrownBy(service::cleanup)
				.isInstanceOf(TransientDataAccessResourceException.class);

		assertThat(count("profile_recommendation_entries")).isEqualTo(2);
		assertThat(count("profile_recommendation_sessions")).isEqualTo(1);
		assertThat(history()).hasSize(2);
		assertThat(counter("deleted", "kind", "entry")).isEqualTo(deleted + 2);
		assertThat(counter("runs", "outcome", "failure")).isEqualTo(failures + 1);
	}

	private ProfileRecommendationCleanupResult whileLocked(
			Runnable lock,
			Callable<ProfileRecommendationCleanupResult> other
	) {
		try (var executor = Executors.newSingleThreadExecutor()) {
			return new TransactionTemplate(transactions).execute(status -> {
				lock.run();
				try {
					return executor.submit(other).get(10, TimeUnit.SECONDS);
				} catch (Exception exception) {
					throw new IllegalStateException(exception);
				}
			});
		}
	}

	private ProfileRecommendationCleanupResult batch(int size) {
		return batches.deleteBatch(now, now.minusDays(7), size);
	}

	private ProfileRecommendationCleanupResult result(
			long sessionCount,
			long entryCount,
			long impressionCount
	) {
		return new ProfileRecommendationCleanupResult(
				sessionCount, entryCount, impressionCount);
	}

	private UUID create() {
		return sessions.createForProfile(viewer, UUID.randomUUID(), 20, null).sessionId();
	}

	private UUID session(LocalDateTime expiresAt, int count) {
		UUID session = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO profile_recommendation_sessions
				(id, owner_profile_id, client_request_id, filter, page_size, entry_count,
				 snapshot_limited, created_at, expires_at)
				VALUES (?, ?, ?, '{}'::jsonb, 20, ?, FALSE, ?, ?)
				""", session, viewer, UUID.randomUUID(), count, now.minusDays(2), expiresAt);
		for (int index = 0; index < count; index++) {
			jdbc.update("""
					INSERT INTO profile_recommendation_entries
					(id, session_id, ordinal, target_profile_id) VALUES (?, ?, ?, ?)
					""", UUID.randomUUID(), session, index, profile());
		}
		return session;
	}

	private UUID shown(LocalDateTime shownAt) {
		UUID person = profile();
		impression(person, shownAt);
		return person;
	}

	private void impression(UUID target, LocalDateTime shownAt) {
		jdbc.update("""
				INSERT INTO profile_recommendation_impressions
				(source_profile_id, target_profile_id, shown_at) VALUES (?, ?, ?)
				ON CONFLICT (source_profile_id, target_profile_id)
				DO UPDATE SET shown_at = EXCLUDED.shown_at
				""", viewer, target, shownAt);
	}

	private UUID profile() {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO profiles (id, username, display_name, status, created_at, updated_at)
				VALUES (?, LEFT(MD5(random()::text), 20), 'Person', 'ACTIVE', ?, ?)
				""", id, now, now);
		return id;
	}

	private List<UUID> history() {
		return jdbc.queryForList("""
				SELECT target_profile_id FROM profile_recommendation_impressions
				WHERE source_profile_id = ?
				""", UUID.class, viewer);
	}

	private boolean exists(UUID session) {
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM profile_recommendation_sessions WHERE id = ?)
				""", Boolean.class, session));
	}

	private long entryCount(UUID session) {
		return jdbc.queryForObject("""
				SELECT COUNT(*) FROM profile_recommendation_entries WHERE session_id = ?
				""", Long.class, session);
	}

	private long count(String table) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
	}

	private double counter(String name, String tag, String value) {
		return metrics.get(METRICS + name).tag(tag, value).counter().count();
	}

	private void setTime(LocalDateTime value) {
		ZoneId zone = ZoneId.systemDefault();
		when(clock.getZone()).thenReturn(zone);
		when(clock.instant()).thenReturn(value.atZone(zone).toInstant());
	}
}
