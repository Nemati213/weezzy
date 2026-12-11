package ru.itmo.nemat.weezzy.recommendation.session;

import jakarta.persistence.EntityManagerFactory;
import jakarta.validation.ConstraintViolationException;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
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
import ru.itmo.nemat.weezzy.profile.ProfileNotFoundException;
import ru.itmo.nemat.weezzy.recommendation.RankedProfileProjection;
import ru.itmo.nemat.weezzy.recommendation.RecommendationCursor;
import ru.itmo.nemat.weezzy.recommendation.RecommendationRankingRepository;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationFilter;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers
@SpringBootTest(properties = {
		"app.lunch.matching.enabled=false", "app.lunch.lifecycle.enabled=false",
		"spring.jpa.open-in-view=false", "app.recommendation.session.max-active-per-profile=3"
})
class ProfileRecommendationSessionCreationTests {
	private static final RecommendationFilter NO_FILTER =
			new RecommendationFilter(null, null, null, null, null, null);

	@Container
	static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
			DockerImageName.parse("pgvector/pgvector:pg17")
					.asCompatibleSubstituteFor("postgres"));

	@Autowired
	private ProfileRecommendationSessionService service;
	@Autowired
	private ProfileRecommendationSessionRepository sessions;
	@Autowired
	private ProfileRecommendationEntryRepository entries;
	@Autowired
	private EntityManagerFactory entityManagerFactory;
	@Autowired
	private PlatformTransactionManager transactionManager;
	@MockitoSpyBean
	private JdbcTemplate jdbc;
	@MockitoSpyBean
	private RecommendationRankingRepository ranking;
	@MockitoSpyBean
	private ProfileRecommendationSessionWriteRepository writer;
	@MockitoBean
	private Clock clock;

	private LocalDateTime now;
	private UUID viewer;
	private UUID skill;
	private UUID interest;
	private UUID goal;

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
		viewer = profile();
		skill = signal("skills");
		interest = signal("interests");
		goal = UUID.randomUUID();
		jdbc.update("INSERT INTO goals (id, code, name, created_at) VALUES (?, ?, ?, ?)",
				goal, goal.toString(), goal.toString(), now);
		link(viewer, "skill", skill);
		link(viewer, "interest", interest);
		link(viewer, "goal", goal);
	}

	@Test
	void savesCurrentFeedOrderWithoutDeliveryMarks() {
		UUID byInterest = candidate("interest", interest);
		UUID byGoal = candidate("goal", goal);
		UUID bySkillAndGoal = candidate("goal", goal);
		link(bySkillAndGoal, "skill", skill);
		List<UUID> tiedBySkill = Stream.of(candidate("skill", skill), candidate("skill", skill))
				.sorted(Comparator.comparing(UUID::toString)).toList();
		profile();

		var result = create(UUID.randomUUID());

		assertThat(result.created()).isTrue();
		assertThat(result.entryCount()).isEqualTo(5);
		assertThat(result.snapshotLimited()).isFalse();
		assertThat(result.pageSize()).isEqualTo(20);
		assertThat(result.createdAt()).isEqualTo(now);
		assertThat(result.expiresAt()).isEqualTo(now.plusDays(1));
		var saved = entries.findWindow(result.sessionId(), 0, 20);
		assertThat(saved).extracting(ProfileRecommendationEntry::getTargetProfileId)
				.containsExactly(bySkillAndGoal, byGoal, tiedBySkill.getFirst(),
						tiedBySkill.getLast(), byInterest)
				.containsExactlyElementsOf(legacyFeedOrder());
		assertThat(saved).extracting(ProfileRecommendationEntry::getOrdinal)
				.containsExactly(0, 1, 2, 3, 4);
		assertThat(saved).allSatisfy(entry -> {
			assertThat(entry.getFirstDeliveredAt()).isNull();
			assertThat(entry.getFirstShownAt()).isNull();
		});
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM profile_recommendation_impressions
				WHERE source_profile_id = ?
				""", Long.class, viewer)).isZero();
	}

	@Test
	void excludesVotedBlockedInactiveAndSanctionedProfiles() {
		UUID available = candidate("skill", skill);
		UUID liked = candidate("skill", skill);
		UUID passed = candidate("skill", skill);
		UUID blocked = candidate("skill", skill);
		UUID blocker = candidate("skill", skill);
		UUID hidden = candidate("skill", skill);
		UUID sanctioned = candidate("skill", skill);
		UUID votedForMe = candidate("goal", goal);
		vote(viewer, liked, "LIKE");
		vote(viewer, passed, "PASS");
		vote(votedForMe, viewer, "LIKE");
		block(viewer, blocked);
		block(blocker, viewer);
		jdbc.update("UPDATE profiles SET status = 'HIDDEN' WHERE id = ?", hidden);
		ban(sanctioned);

		assertThat(orderOf(create(UUID.randomUUID()))).containsExactly(votedForMe, available);
	}

	@Test
	void impressionCooldownIsHardWithExactBoundary() {
		UUID fresh = candidate("skill", skill);
		UUID atBoundary = candidate("skill", skill);
		UUID outside = candidate("skill", skill);
		impression(viewer, fresh, now.minusDays(1));
		impression(viewer, atBoundary, now.minusDays(7));
		impression(viewer, outside, now.minusDays(7).minusNanos(1000));
		impression(outside, atBoundary, now);

		assertThat(orderOf(create(UUID.randomUUID()))).containsExactly(outside);
		setTime(now.plusNanos(1000));
		assertThat(orderOf(create(UUID.randomUUID())))
				.containsExactlyInAnyOrder(outside, atBoundary);
	}

	@Test
	void removedVoteReturnsProfileOnlyToNewSession() {
		UUID target = candidate("skill", skill);
		vote(viewer, target, "PASS");
		var before = create(UUID.randomUUID());

		jdbc.update("DELETE FROM profile_votes WHERE source_profile_id = ?", viewer);

		assertThat(orderOf(before)).isEmpty();
		assertThat(orderOf(create(UUID.randomUUID()))).containsExactly(target);
	}

	@Test
	void profileWithoutSignalsGetsRestorableEmptySession() {
		candidate("skill", skill);
		viewer = profile();
		UUID key = UUID.randomUUID();

		var result = create(key);

		assertThat(result.entryCount()).isZero();
		assertThat(result.snapshotLimited()).isFalse();
		assertThat(create(key).sessionId()).isEqualTo(result.sessionId());
	}

	@Test
	void filterIsAppliedStoredAndComparedRegardlessOfSetOrder() {
		UUID second = candidate("skill", skill);
		UUID third = candidate("skill", skill);
		UUID fourth = candidate("skill", skill);
		jdbc.update("UPDATE profiles SET course = 2, faculty = 'CT' WHERE id = ?", second);
		jdbc.update("UPDATE profiles SET course = 3, faculty = 'CT' WHERE id = ?", third);
		jdbc.update("UPDATE profiles SET course = 4, faculty = 'CT' WHERE id = ?", fourth);
		UUID key = UUID.randomUUID();
		var filter = new RecommendationFilter("CT", null, Set.of(2, 3), null, null, null);

		var original = service.createForProfile(viewer, key, 20, filter);

		assertThat(orderOf(original)).containsExactlyInAnyOrder(second, third);
		assertThat(sessions.findById(original.sessionId()).orElseThrow().getFilter())
				.isEqualTo(filter);
		var same = new RecommendationFilter(" CT ", "", Set.of(3, 2), Set.of(), null, null);
		var repeated = service.createForProfile(viewer, key, 20, same);
		assertThat(repeated.created()).isFalse();
		assertThat(repeated.sessionId()).isEqualTo(original.sessionId());
		var other = new RecommendationFilter("CT", null, Set.of(2), null, null, null);
		assertThatThrownBy(() -> service.createForProfile(viewer, key, 20, other))
				.isInstanceOf(ProfileRecommendationSessionConflictException.class);
		assertThatThrownBy(() -> service.createForProfile(viewer, key, 20, null))
				.isInstanceOf(ProfileRecommendationSessionConflictException.class);
	}

	@Test
	void missingFilterEqualsEmptyFilter() {
		UUID key = UUID.randomUUID();
		var original = service.createForProfile(viewer, key, 20, null);

		assertThat(service.createForProfile(viewer, key, 20, NO_FILTER).sessionId())
				.isEqualTo(original.sessionId());
	}

	@Test
	void retryPreservesOrderAndExpiryWithoutRankingOrEviction() {
		UUID target = candidate("skill", skill);
		UUID key = UUID.randomUUID();
		var original = create(key);
		create(UUID.randomUUID());
		create(UUID.randomUUID());
		vote(viewer, target, "LIKE");
		candidate("goal", goal);
		setTime(now.plusHours(1));
		clearInvocations(ranking, writer);

		var repeated = create(key);

		assertThat(repeated.created()).isFalse();
		assertThat(repeated.sessionId()).isEqualTo(original.sessionId());
		assertThat(repeated.createdAt()).isEqualTo(original.createdAt());
		assertThat(repeated.expiresAt()).isEqualTo(original.expiresAt());
		assertThat(orderOf(repeated)).containsExactly(target);
		assertThat(sessions.findActiveByOwner(viewer, now)).hasSize(3);
		verify(ranking, never()).findRankedProfiles(any(), any(), anyInt(), any(), any());
		verify(writer, never()).insertEntries(any(), anyList());
		assertThatThrownBy(() -> service.createForProfile(viewer, key, 10, NO_FILTER))
				.isInstanceOf(ProfileRecommendationSessionConflictException.class);
	}

	@Test
	void expiredKeyReturnsNotFoundWithoutRecreatingSession() {
		UUID key = UUID.randomUUID();
		var original = create(key);
		setTime(original.expiresAt());

		assertThatThrownBy(() -> create(key))
				.isInstanceOf(ProfileRecommendationSessionNotFoundException.class);
		assertThat(sessions.findByOwnerProfileIdAndClientRequestId(viewer, key)).get()
				.extracting(ProfileRecommendationSession::getId)
				.isEqualTo(original.sessionId());
		assertThat(create(UUID.randomUUID()).created()).isTrue();
	}

	@Test
	void evictsOldestThenSmallestIdAndPreservesImpressionsAndForeignSessions() {
		UUID target = candidate("skill", skill);
		var foreign = service.createForProfile(target, UUID.randomUUID(), 20, null);
		var created = List.of(create(UUID.randomUUID()), create(UUID.randomUUID()),
				create(UUID.randomUUID()));
		UUID oldest = created.stream().map(ProfileRecommendationSessionResult::sessionId)
				.min(Comparator.comparing(UUID::toString)).orElseThrow();
		impression(viewer, target, now);
		setTime(now.plusSeconds(1));

		var added = create(UUID.randomUUID());

		assertThat(sessions.findById(oldest)).isEmpty();
		assertThat(entries.findWindow(oldest, 0, 20)).isEmpty();
		assertThat(sessions.findById(added.sessionId())).isPresent();
		assertThat(sessions.findById(foreign.sessionId())).isPresent();
		assertThat(sessions.findActiveByOwner(viewer, now)).hasSize(3);
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM profile_recommendation_impressions
				WHERE source_profile_id = ?
				""", Long.class, viewer)).isEqualTo(1);
	}

	@Test
	void failureAfterInsertRollsBackNewSessionAndPreservesOldOnes() {
		candidate("skill", skill);
		var kept = List.of(create(UUID.randomUUID()), create(UUID.randomUUID()),
				create(UUID.randomUUID()));
		UUID key = UUID.randomUUID();
		long entryCount = countEntries();
		doAnswer(invocation -> {
			invocation.callRealMethod();
			throw new IllegalStateException("Simulated failure after insert");
		}).when(AopTestUtils.<ProfileRecommendationSessionWriteRepository>
				getUltimateTargetObject(writer)).insertEntries(any(), anyList());

		assertThatThrownBy(() -> create(key))
				.hasRootCauseInstanceOf(IllegalStateException.class)
				.hasRootCauseMessage("Simulated failure after insert");

		assertThat(sessions.findByOwnerProfileIdAndClientRequestId(viewer, key)).isEmpty();
		assertThat(countEntries()).isEqualTo(entryCount);
		assertThat(sessions.findActiveByOwner(viewer, now))
				.extracting(ProfileRecommendationSession::getId)
				.containsExactlyInAnyOrderElementsOf(kept.stream()
						.map(ProfileRecommendationSessionResult::sessionId).toList());
	}

	@Test
	void snapshotIsLimitedToOneThousandAndInsertedInBatches() {
		candidates(1000);
		var exact = create(UUID.randomUUID());
		assertThat(exact.entryCount()).isEqualTo(1000);
		assertThat(exact.snapshotLimited()).isFalse();

		UUID best = candidate("skill", skill);
		link(best, "goal", goal);
		clearInvocations(jdbc, ranking);
		var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		try {
			statistics.clear();
			UUID key = UUID.randomUUID();
			var limited = create(key);

			assertThat(limited.entryCount()).isEqualTo(1000);
			assertThat(limited.snapshotLimited()).isTrue();
			assertThat(statistics.getEntityLoadCount()).isLessThanOrEqualTo(3);
			assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(10);
			verify(ranking, times(1)).findRankedProfiles(any(), any(), anyInt(), any(), any());
			verify(jdbc, times(2))
					.batchUpdate(anyString(), any(BatchPreparedStatementSetter.class));
			assertThat(create(key).snapshotLimited()).isTrue();
			var saved = entries.findWindow(limited.sessionId(), 0, 2000);
			assertThat(saved).hasSize(1000);
			assertThat(saved.getFirst().getTargetProfileId()).isEqualTo(best);
			assertThat(saved).extracting(ProfileRecommendationEntry::getTargetProfileId)
					.doesNotHaveDuplicates();
			for (int ordinal = 0; ordinal < saved.size(); ordinal++) {
				assertThat(saved.get(ordinal).getOrdinal()).isEqualTo(ordinal);
			}
		} finally {
			statistics.setStatisticsEnabled(false);
		}
	}

	@Test
	void concurrentSameKeyCreatesOneSession() throws Exception {
		candidate("skill", skill);
		UUID key = UUID.randomUUID();

		var results = concurrent(key, key);

		assertThat(results).extracting(ProfileRecommendationSessionResult::sessionId)
				.containsOnly(results.getFirst().sessionId());
		assertThat(results.stream().filter(ProfileRecommendationSessionResult::created))
				.hasSize(1);
		assertThat(sessions.findActiveByOwner(viewer, now)).hasSize(1);
		assertThat(orderOf(results.getFirst())).hasSize(1);
	}

	@Test
	void concurrentDifferentKeysCannotExceedActiveLimit() throws Exception {
		create(UUID.randomUUID());
		create(UUID.randomUUID());
		setTime(now.plusMinutes(1));

		assertThat(concurrent(UUID.randomUUID(), UUID.randomUUID()))
				.allMatch(ProfileRecommendationSessionResult::created);

		assertThat(sessions.findActiveByOwner(viewer, now)).hasSize(3);
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void waitingCreatorUsesCommittedImpressionOrIgnoresRolledBackOne(boolean rollback)
			throws Exception {
		UUID target = candidate("skill", skill);
		clearInvocations(writer);

		var pending = createWhileOwnerLocked(rollback, () -> {
			writer.serializeOwner(viewer);
			impression(viewer, target, now);
		});

		var created = pending.get(30, TimeUnit.SECONDS);
		assertThat(orderOf(created))
				.containsExactlyElementsOf(rollback ? List.of(target) : List.of());
		verify(writer, times(rollback ? 2 : 3)).serializeOwner(viewer);
	}

	@Test
	void creatorWaitingForAccountDeletionDoesNotLeaveSession() throws Exception {
		var pending = createWhileOwnerLocked(false, () -> {
			jdbc.update("UPDATE profiles SET status = 'DELETED' WHERE id = ?", viewer);
			sessions.deleteAllByOwnerProfileId(viewer);
		});

		assertThatThrownBy(() -> pending.get(30, TimeUnit.SECONDS))
				.isInstanceOf(ExecutionException.class)
				.hasCauseInstanceOf(ProfileNotFoundException.class);
		assertThat(sessions.findActiveByOwner(viewer, now)).isEmpty();
	}

	@Test
	void invalidInputMissingAndSanctionedOwnersDoNotCreateSessions() {
		UUID key = UUID.randomUUID();
		assertThatThrownBy(() -> service.createForProfile(viewer, key, 0, null))
				.isInstanceOf(ConstraintViolationException.class);
		assertThatThrownBy(() -> service.createForProfile(viewer, key, 51, null))
				.isInstanceOf(ConstraintViolationException.class);
		assertThatThrownBy(() -> service.createForProfile(viewer, null, 20, null))
				.isInstanceOf(ConstraintViolationException.class);
		var invalidCourse = new RecommendationFilter(null, null, Set.of(7), null, null, null);
		assertThatThrownBy(() -> service.createForProfile(viewer, key, 20, invalidCourse))
				.isInstanceOf(ConstraintViolationException.class);
		assertThatThrownBy(() -> service.createForProfile(UUID.randomUUID(), key, 20, null))
				.isInstanceOf(ProfileNotFoundException.class);
		ban(viewer);
		assertThatThrownBy(() -> create(key)).isInstanceOf(ProfileNotFoundException.class);
		assertThat(sessions.findActiveByOwner(viewer, now)).isEmpty();
	}

	private Future<ProfileRecommendationSessionResult> createWhileOwnerLocked(
			boolean rollback,
			Runnable change
	) {
		var pending = new AtomicReference<Future<ProfileRecommendationSessionResult>>();
		try (var executor = Executors.newSingleThreadExecutor()) {
			new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
				change.run();
				pending.set(executor.submit(() -> create(UUID.randomUUID())));
				awaitCreatorLock();
				if (rollback) {
					status.setRollbackOnly();
				}
			});
		}
		return pending.get();
	}

	private void awaitCreatorLock() {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (System.nanoTime() < deadline) {
			jdbc.execute("SELECT pg_stat_clear_snapshot()");
			if (Boolean.TRUE.equals(jdbc.queryForObject("""
					SELECT EXISTS (SELECT 1 FROM pg_stat_activity
					WHERE datname = current_database() AND pid <> pg_backend_pid()
					  AND wait_event_type = 'Lock' AND LOWER(query) LIKE '%update profiles%')
					""", Boolean.class))) {
				return;
			}
			try {
				Thread.sleep(20);
			} catch (InterruptedException exception) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException(exception);
			}
		}
		throw new AssertionError("Creator did not wait for the owner lock");
	}

	private List<ProfileRecommendationSessionResult> concurrent(UUID first, UUID second)
			throws Exception {
		try (var executor = Executors.newFixedThreadPool(2)) {
			CountDownLatch ready = new CountDownLatch(2);
			CountDownLatch start = new CountDownLatch(1);
			var tasks = new ArrayList<Future<ProfileRecommendationSessionResult>>();
			for (UUID key : List.of(first, second)) {
				tasks.add(executor.submit(() -> {
					ready.countDown();
					assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
					return create(key);
				}));
			}
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			return List.of(tasks.getFirst().get(30, TimeUnit.SECONDS),
					tasks.getLast().get(30, TimeUnit.SECONDS));
		}
	}

	private ProfileRecommendationSessionResult create(UUID key) {
		return service.createForProfile(viewer, key, 20, NO_FILTER);
	}

	private List<UUID> orderOf(ProfileRecommendationSessionResult session) {
		return entries.findWindow(session.sessionId(), 0, session.entryCount()).stream()
				.map(ProfileRecommendationEntry::getTargetProfileId).toList();
	}

	private List<UUID> legacyFeedOrder() {
		List<UUID> order = new ArrayList<>();
		RecommendationCursor cursor = null;
		List<RankedProfileProjection> page;
		do {
			page = ranking.findRankedProfiles(viewer, cursor, 2, NO_FILTER, now.minusDays(7));
			page.forEach(ranked -> order.add(ranked.profileId()));
			if (!page.isEmpty()) {
				cursor = new RecommendationCursor(
						page.getLast().score(), page.getLast().profileId());
			}
		} while (!page.isEmpty());
		return order;
	}

	private void setTime(LocalDateTime value) {
		ZoneId zone = ZoneId.systemDefault();
		when(clock.getZone()).thenReturn(zone);
		when(clock.instant()).thenReturn(value.atZone(zone).toInstant());
	}

	private long countEntries() {
		return jdbc.queryForObject(
				"SELECT COUNT(*) FROM profile_recommendation_entries", Long.class);
	}

	private UUID profile() {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO profiles (id, display_name, status, created_at, updated_at)
				VALUES (?, 'Person', 'ACTIVE', ?, ?)
				""", id, now, now);
		return id;
	}

	private UUID candidate(String signal, UUID signalId) {
		UUID id = profile();
		link(id, signal, signalId);
		return id;
	}

	private void candidates(int count) {
		String prefix = UUID.randomUUID().toString();
		jdbc.update("""
				INSERT INTO profiles (id, display_name, status, created_at, updated_at)
				SELECT md5(? || number)::uuid, 'Person', 'ACTIVE', ?, ?
				FROM generate_series(1, ?) number
				""", prefix, now, now, count);
		jdbc.update("""
				INSERT INTO profile_skills (profile_id, skill_id, created_at)
				SELECT md5(? || number)::uuid, ?, ? FROM generate_series(1, ?) number
				""", prefix, skill, now, count);
	}

	private UUID signal(String table) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO " + table + " (id, name, created_at) VALUES (?, ?, ?)",
				id, id.toString(), now);
		return id;
	}

	private void link(UUID profileId, String signal, UUID signalId) {
		jdbc.update("INSERT INTO profile_" + signal + "s (profile_id, " + signal
				+ "_id, created_at) VALUES (?, ?, ?)", profileId, signalId, now);
	}

	private void vote(UUID source, UUID target, String action) {
		jdbc.update("""
				INSERT INTO profile_votes
				(source_profile_id, target_profile_id, action, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?)
				""", source, target, action, now, now);
	}

	private void block(UUID blocker, UUID blocked) {
		jdbc.update("INSERT INTO profile_blocks VALUES (?, ?, ?)", blocker, blocked, now);
	}

	private void impression(UUID source, UUID target, LocalDateTime shownAt) {
		jdbc.update("INSERT INTO profile_recommendation_impressions VALUES (?, ?, ?)",
				source, target, shownAt);
	}

	private void ban(UUID profileId) {
		UUID user = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO users (id, email, password_hash, role, created_at)
				VALUES (?, ?, 'unused', 'USER', ?)
				""", user, user + "@test.local", now);
		jdbc.update("UPDATE profiles SET user_id = ? WHERE id = ?", user, profileId);
		jdbc.update("""
				INSERT INTO account_sanctions
				(id, target_user_id, type, status, reason, created_by_user_id,
				 created_at, updated_at)
				VALUES (?, ?, 'PERMANENT_BAN', 'ACTIVE', 'Test', ?, ?, ?)
				""", UUID.randomUUID(), user, user, now, now);
	}
}
