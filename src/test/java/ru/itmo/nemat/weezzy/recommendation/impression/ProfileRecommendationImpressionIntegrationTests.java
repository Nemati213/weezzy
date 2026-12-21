package ru.itmo.nemat.weezzy.recommendation.impression;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import ru.itmo.nemat.weezzy.connection.ProfilePairLockService;
import ru.itmo.nemat.weezzy.connection.vote.ProfileVoteAction;
import ru.itmo.nemat.weezzy.connection.vote.ProfileVoteService;
import ru.itmo.nemat.weezzy.profile.ProfileNotFoundException;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationSessionPageResponse;
import ru.itmo.nemat.weezzy.recommendation.page.ProfileRecommendationPageService;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationEntry;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationEntryRepository;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionNotFoundException;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionService;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(properties = {
		"app.lunch.matching.enabled=false", "app.lunch.lifecycle.enabled=false",
		"spring.jpa.open-in-view=false"
})
class ProfileRecommendationImpressionIntegrationTests {
	private static final String BASE = "/api/recommendations/me/sessions/";

	@Container
	static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
			DockerImageName.parse("pgvector/pgvector:pg17")
					.asCompatibleSubstituteFor("postgres"));

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private ObjectMapper mapper;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private ProfileRecommendationSessionImpressionService service;
	@Autowired
	private ProfileRecommendationSessionService sessions;
	@Autowired
	private ProfileRecommendationPageService pages;
	@Autowired
	private ProfileRecommendationEntryRepository entries;
	@Autowired
	private ProfileVoteService votes;
	@Autowired
	private ProfilePairLockService pairLocks;
	@Autowired
	private PlatformTransactionManager transactionManager;
	@Autowired
	private EntityManagerFactory entityManagerFactory;
	@MockitoSpyBean
	private ProfileRecommendationImpressionWriteRepository writer;
	@MockitoBean
	private Clock clock;

	private AuthenticatedTestUser user;
	private UUID viewer;
	private UUID skill;
	private LocalDateTime now;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@BeforeEach
	void setUp() throws Exception {
		now = LocalDateTime.now().withNano(0);
		setTime(now);
		user = AuthenticatedTestUser.register(mockMvc, mapper);
		viewer = UUID.fromString(user.createProfile("Viewer").id());
		skill = UUID.randomUUID();
		jdbc.update("INSERT INTO skills (id, name, created_at) VALUES (?, ?, ?)",
				skill, skill.toString(), now);
		linkSkill(viewer);
	}

	@Test
	void deliveryIsNotAnImpressionAndRepeatChangesNothing() throws Exception {
		UUID person = candidates(1).getFirst();
		UUID session = session(20);
		UUID entry = entryIds(session).getFirst();
		mockMvc.perform(user.authorize(get(BASE + session))).andExpect(status().isOk());
		assertThat(shown(entry)).isNull();
		assertThat(lastShown(person)).isNull();

		setTime(now.plusSeconds(2));
		send(session, List.of(entry))
				.andExpect(status().isNoContent())
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
		setTime(now.plusHours(1));
		send(session, List.of(entry)).andExpect(status().isNoContent());

		assertThat(shown(entry)).isEqualTo(now.plusSeconds(2));
		assertThat(lastShown(person)).isEqualTo(now.plusSeconds(2));
		assertThat(events(person)).containsExactly(now.plusSeconds(2));
	}

	@Test
	void shownProfilesLeaveOnlyNewSessionsUntilCooldownEnds() {
		List<UUID> people = candidates(3);
		UUID session = session(20);
		var before = deliver(session);

		record(session, entryIds(session).subList(0, 2));

		assertThat(pages.findForProfile(viewer, session, null)).isEqualTo(before);
		assertThat(targets(session(20))).containsExactly(people.get(2));
		setTime(now.plusDays(7));
		assertThat(targets(session(20))).containsExactly(people.get(2));
		setTime(now.plusDays(7).plusSeconds(1));
		assertThat(targets(session(20))).containsExactlyElementsOf(people);
	}

	@Test
	void batchMaySpanPagesAndAnotherSessionAdvancesHistory() {
		List<UUID> people = candidates(2);
		UUID first = session(1);
		UUID second = session(20);
		var page = deliver(first);
		pages.findForProfile(viewer, first, page.nextCursor());
		deliver(second);

		record(first, entryIds(first));
		setTime(now.plusHours(2));
		record(second, entryIds(second).subList(0, 1));

		assertThat(lastShown(people.get(0))).isEqualTo(now.plusHours(2));
		assertThat(lastShown(people.get(1))).isEqualTo(now);
		assertThat(events(people.get(0))).containsExactly(now, now.plusHours(2));
	}

	@Test
	void votedProfileIsStillRecorded() {
		UUID person = candidates(1).getFirst();
		UUID session = session(20);
		deliver(session);
		votes.vote(viewer, person, ProfileVoteAction.PASS);

		record(session, entryIds(session));

		assertThat(lastShown(person)).isEqualTo(now);
	}

	@ParameterizedTest
	@ValueSource(strings = {"missing", "foreign-session", "undelivered"})
	void invalidEntryRejectsWholeBatch(String reason) throws Exception {
		List<UUID> people = candidates(2);
		UUID session = session(20);
		UUID another = session(20);
		deliver(session);
		deliver(another);
		var ids = new ArrayList<>(entryIds(session));
		switch (reason) {
			case "missing" -> ids.set(1, UUID.randomUUID());
			case "foreign-session" -> ids.set(1, entryIds(another).getLast());
			case "undelivered" -> jdbc.update("""
					UPDATE profile_recommendation_entries
					SET first_delivered_at = NULL WHERE id = ?
					""", ids.getLast());
			default -> throw new IllegalArgumentException(reason);
		}

		send(session, ids).andExpect(status().isNotFound());

		assertThat(shown(ids.getFirst())).isNull();
		assertThat(people).allSatisfy(person -> {
			assertThat(lastShown(person)).isNull();
			assertThat(events(person)).isEmpty();
		});
	}

	@Test
	void rejectsDuplicateAndOversizedBatches() throws Exception {
		candidates(1);
		UUID session = session(20);
		deliver(session);
		UUID entry = entryIds(session).getFirst();

		send(session, List.of(entry, entry)).andExpect(status().isBadRequest());
		send(session, IntStream.range(0, 51).mapToObj(index -> UUID.randomUUID()).toList())
				.andExpect(status().isBadRequest());

		assertThat(shown(entry)).isNull();
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"entryIds\":null}", "{\"entryIds\":[]}",
			"{\"entryIds\":[null]}", "{\"entryIds\":[\"bad-uuid\"]}", "null"})
	void rejectsInvalidBody(String body) throws Exception {
		mockMvc.perform(user.authorize(post(BASE + UUID.randomUUID() + "/impressions"))
						.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest());
	}

	@Test
	void requiresJwtAndHidesForeignUnknownAndExpiredSessions() throws Exception {
		candidates(1);
		UUID session = session(20);
		deliver(session);
		var ids = entryIds(session);
		String body = mapper.writeValueAsString(Map.of("entryIds", ids));
		mockMvc.perform(post(BASE + session + "/impressions")
						.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		var withoutProfile = AuthenticatedTestUser.register(mockMvc, mapper);
		mockMvc.perform(withoutProfile.authorize(post(BASE + session + "/impressions"))
						.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isNotFound());
		withoutProfile.createProfile("Stranger");
		mockMvc.perform(withoutProfile.authorize(post(BASE + session + "/impressions"))
						.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isNotFound());
		send(UUID.randomUUID(), ids).andExpect(status().isNotFound());
		setTime(now.plusDays(1));
		send(session, ids).andExpect(status().isNotFound());

		assertThat(shown(ids.getFirst())).isNull();
	}

	@Test
	void sanctionedViewerCannotRecordImpressions() throws Exception {
		candidates(1);
		UUID session = session(20);
		deliver(session);
		ban(UUID.fromString(user.userId()));

		send(session, entryIds(session)).andExpect(status().isForbidden());
		assertThatThrownBy(() -> record(session, entryIds(session)))
				.isInstanceOf(ProfileNotFoundException.class);

		assertThat(shown(entryIds(session).getFirst())).isNull();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"hidden", "deleted", "banned", "blocked", "blocker", "physically-deleted"
	})
	void delayedUnavailableProfileIsSkippedWhileOthersAreRecorded(String reason)
			throws Exception {
		List<UUID> people = candidates(2);
		UUID unavailable = people.getFirst();
		UUID session = session(20);
		deliver(session);
		var ids = entryIds(session);
		switch (reason) {
			case "hidden" -> setStatus(unavailable, "HIDDEN");
			case "deleted" -> setStatus(unavailable, "DELETED");
			case "banned" -> {
				UUID account = UUID.randomUUID();
				jdbc.update("""
						INSERT INTO users (id, email, password_hash, role, created_at)
						VALUES (?, ?, 'unused', 'USER', ?)
						""", account, account + "@test.local", now);
				jdbc.update("UPDATE profiles SET user_id = ? WHERE id = ?",
						account, unavailable);
				ban(account);
			}
			case "blocked" -> block(viewer, unavailable);
			case "blocker" -> block(unavailable, viewer);
			case "physically-deleted" ->
					jdbc.update("DELETE FROM profiles WHERE id = ?", unavailable);
			default -> throw new IllegalArgumentException(reason);
		}

		send(session, ids).andExpect(status().isNoContent());

		assertThat(shown(ids.getFirst())).isNull();
		assertThat(lastShown(unavailable)).isNull();
		assertThat(events(unavailable)).isEmpty();
		assertThat(lastShown(people.getLast())).isEqualTo(now);
	}

	@Test
	void rollbackRevertsEntryHistoryAndEvents() {
		UUID person = candidates(1).getFirst();
		UUID session = session(20);
		deliver(session);

		assertThatThrownBy(() -> inTransaction(() -> {
			record(session, entryIds(session));
			throw new IllegalStateException("abort");
		})).isInstanceOf(IllegalStateException.class);

		assertThat(shown(entryIds(session).getFirst())).isNull();
		assertThat(lastShown(person)).isNull();
		assertThat(events(person)).isEmpty();
	}

	@Test
	void clockRollbackDoesNotPrecedeDeliveryOrMoveHistoryBack() {
		UUID person = candidates(1).getFirst();
		UUID first = session(20);
		UUID second = session(20);
		deliver(first);
		deliver(second);
		setTime(now.plusMinutes(10));
		record(first, entryIds(first));
		setTime(now.minusSeconds(1));
		record(second, entryIds(second));

		assertThat(shown(entryIds(second).getFirst())).isEqualTo(now);
		assertThat(lastShown(person)).isEqualTo(now.plusMinutes(10));
	}

	@Test
	void concurrentEventsOfOneSessionWriteOnce() throws Exception {
		UUID person = candidates(1).getFirst();
		UUID session = session(20);
		deliver(session);

		concurrently(session, session);

		verify(writer, times(1)).record(any(), any(), any(), any());
		assertThat(lastShown(person)).isEqualTo(now);
		assertThat(events(person)).hasSize(1);
	}

	@Test
	void concurrentSessionsKeepBothEntriesAndOneHistoryRow() throws Exception {
		UUID person = candidates(1).getFirst();
		UUID first = session(20);
		UUID second = session(20);
		deliver(first);
		deliver(second);

		concurrently(first, second);

		assertThat(shown(entryIds(first).getFirst())).isEqualTo(now);
		assertThat(shown(entryIds(second).getFirst())).isEqualTo(now);
		assertThat(lastShown(person)).isEqualTo(now);
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void waitingSessionCreatorSeesCommittedImpression(boolean rollback) throws Exception {
		UUID person = candidates(1).getFirst();
		UUID session = session(20);
		deliver(session);

		var created = runWhileOwnerLocked(
				rollback,
				() -> record(session, entryIds(session)),
				() -> session(20)
		).get(30, TimeUnit.SECONDS);

		assertThat(targets(created))
				.containsExactlyElementsOf(rollback ? List.of(person) : List.of());
	}

	@Test
	void expiryIsCheckedAfterWaitingForOwnerLock() {
		UUID person = candidates(1).getFirst();
		UUID session = session(20);
		deliver(session);
		var ids = entryIds(session);

		var pending = runWhileOwnerLocked(false, this::lockOwner, () -> {
			record(session, ids);
			return null;
		}, () -> setTime(now.plusDays(1)));

		assertThatThrownBy(() -> pending.get(30, TimeUnit.SECONDS))
				.isInstanceOf(ExecutionException.class)
				.hasCauseInstanceOf(ProfileRecommendationSessionNotFoundException.class);
		assertThat(lastShown(person)).isNull();
	}

	@Test
	void impressionWaitingForAccountDeletionIsRejected() {
		UUID person = candidates(1).getFirst();
		UUID session = session(20);
		deliver(session);
		var ids = entryIds(session);

		var pending = runWhileOwnerLocked(false, () -> setStatus(viewer, "DELETED"), () -> {
			record(session, ids);
			return null;
		});

		assertThatThrownBy(() -> pending.get(30, TimeUnit.SECONDS))
				.isInstanceOf(ExecutionException.class)
				.hasCauseInstanceOf(ProfileNotFoundException.class);
		assertThat(lastShown(person)).isNull();
	}

	@Test
	void targetLockedByAnotherVoteDoesNotDelayImpression() {
		List<UUID> people = candidates(2);
		UUID session = session(20);
		deliver(session);
		var ids = entryIds(session);

		try (var executor = Executors.newSingleThreadExecutor()) {
			inTransaction(() -> {
				pairLocks.lock(people.getFirst(), people.getLast());
				assertThat(executor.submit(() -> {
					record(session, ids);
					return true;
				}).get(10, TimeUnit.SECONDS)).isTrue();
				return null;
			});
		}

		assertThat(people).allSatisfy(person ->
				assertThat(lastShown(person)).isEqualTo(now));
	}

	@Test
	void fiftyEntriesUseSameNumberOfQueriesAsOne() {
		List<UUID> people = candidates(50);
		UUID single = session(1);
		UUID full = session(50);
		deliver(single);
		deliver(full);
		var singleIds = entryIds(single).subList(0, 1);
		var fullIds = entryIds(full);
		var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		try {
			statistics.clear();
			record(single, singleIds);
			long count = statistics.getPrepareStatementCount();
			clearInvocations(writer);
			statistics.clear();
			record(full, fullIds);

			assertThat(statistics.getPrepareStatementCount())
					.isEqualTo(count).isLessThanOrEqualTo(7);
			verify(writer, times(1)).record(any(), any(), any(), any());
		} finally {
			statistics.setStatisticsEnabled(false);
		}
		assertThat(people).allSatisfy(person ->
				assertThat(lastShown(person)).isEqualTo(now));
		assertThat(events(people.getLast())).hasSize(1);
	}

	private void concurrently(UUID first, UUID second) throws Exception {
		clearInvocations(writer);
		try (var executor = Executors.newFixedThreadPool(2)) {
			CountDownLatch ready = new CountDownLatch(2);
			CountDownLatch start = new CountDownLatch(1);
			var futures = new ArrayList<Future<?>>();
			for (UUID session : List.of(first, second)) {
				var ids = entryIds(session);
				futures.add(executor.submit(() -> {
					ready.countDown();
					assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
					record(session, ids);
					return null;
				}));
			}
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			for (var future : futures) {
				future.get(30, TimeUnit.SECONDS);
			}
		}
	}

	private <T> Future<T> runWhileOwnerLocked(
			boolean rollback,
			Runnable change,
			Callable<T> waiting
	) {
		return runWhileOwnerLocked(rollback, change, waiting, () -> {
		});
	}

	private <T> Future<T> runWhileOwnerLocked(
			boolean rollback,
			Runnable change,
			Callable<T> waiting,
			Runnable beforeRelease
	) {
		var pending = new AtomicReference<Future<T>>();
		try (var executor = Executors.newSingleThreadExecutor()) {
			new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
				change.run();
				pending.set(executor.submit(waiting));
				awaitOwnerLock();
				beforeRelease.run();
				if (rollback) {
					status.setRollbackOnly();
				}
			});
		}
		return pending.get();
	}

	private void awaitOwnerLock() {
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
		throw new AssertionError("Nobody waited for the owner lock");
	}

	private void lockOwner() {
		jdbc.update("UPDATE profiles SET id = id WHERE id = ?", viewer);
	}

	private void inTransaction(Callable<?> action) {
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			try {
				action.call();
			} catch (RuntimeException exception) {
				throw exception;
			} catch (Exception exception) {
				throw new AssertionError(exception);
			}
		});
	}

	private UUID session(int pageSize) {
		return sessions.createForProfile(viewer, UUID.randomUUID(), pageSize, null)
				.sessionId();
	}

	private RecommendationSessionPageResponse deliver(UUID session) {
		return pages.findForProfile(viewer, session, null);
	}

	private void record(UUID session, List<UUID> ids) {
		service.recordForProfile(viewer, session, ids);
	}

	private ResultActions send(UUID session, List<UUID> ids) throws Exception {
		return mockMvc.perform(user.authorize(post(BASE + session + "/impressions"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(mapper.writeValueAsString(Map.of("entryIds", ids))));
	}

	private List<UUID> entryIds(UUID session) {
		return entries.findWindow(session, 0, 50).stream()
				.map(ProfileRecommendationEntry::getId).toList();
	}

	private List<UUID> targets(UUID session) {
		return entries.findWindow(session, 0, 50).stream()
				.map(ProfileRecommendationEntry::getTargetProfileId).toList();
	}

	private LocalDateTime shown(UUID entry) {
		return entries.findById(entry).orElseThrow().getFirstShownAt();
	}

	private LocalDateTime lastShown(UUID target) {
		return jdbc.queryForList("""
				SELECT shown_at FROM profile_recommendation_impressions
				WHERE source_profile_id = ? AND target_profile_id = ?
				""", LocalDateTime.class, viewer, target).stream().findFirst().orElse(null);
	}

	private List<LocalDateTime> events(UUID target) {
		return jdbc.queryForList("""
				SELECT occurred_at FROM profile_interaction_events
				WHERE source_profile_id = ? AND target_profile_id = ?
				  AND event_type = 'RECOMMENDATION_IMPRESSION'
				ORDER BY occurred_at
				""", LocalDateTime.class, viewer, target);
	}

	private List<UUID> candidates(int count) {
		List<UUID> ids = new ArrayList<>();
		for (int index = 0; index < count; index++) {
			UUID id = UUID.randomUUID();
			jdbc.update("""
					INSERT INTO profiles (id, username, display_name, status, created_at, updated_at)
					VALUES (?, LEFT(MD5(random()::text), 20), 'Person', 'ACTIVE', ?, ?)
					""", id, now, now);
			linkSkill(id);
			ids.add(id);
		}
		return ids.stream().sorted(Comparator.comparing(UUID::toString)).toList();
	}

	private void linkSkill(UUID profileId) {
		jdbc.update("""
				INSERT INTO profile_skills (profile_id, skill_id, created_at)
				VALUES (?, ?, ?)
				""", profileId, skill, now);
	}

	private void setStatus(UUID profileId, String status) {
		jdbc.update("UPDATE profiles SET status = ? WHERE id = ?", status, profileId);
	}

	private void block(UUID blocker, UUID blocked) {
		jdbc.update("INSERT INTO profile_blocks VALUES (?, ?, ?)", blocker, blocked, now);
	}

	private void ban(UUID userId) {
		jdbc.update("""
				INSERT INTO account_sanctions
				(id, target_user_id, type, status, reason, created_by_user_id,
				 created_at, updated_at)
				VALUES (?, ?, 'PERMANENT_BAN', 'ACTIVE', 'Test', ?, ?, ?)
				""", UUID.randomUUID(), userId, userId, now, now);
	}

	private void setTime(LocalDateTime value) {
		ZoneId zone = ZoneId.systemDefault();
		when(clock.getZone()).thenReturn(zone);
		when(clock.instant()).thenReturn(value.atZone(zone).toInstant());
	}
}
