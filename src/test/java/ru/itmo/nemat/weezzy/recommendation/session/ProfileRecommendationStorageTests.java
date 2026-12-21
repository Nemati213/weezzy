package ru.itmo.nemat.weezzy.recommendation.session;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationFilter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
@SpringBootTest(properties = {
		"app.lunch.matching.enabled=false", "app.lunch.lifecycle.enabled=false",
		"spring.jpa.open-in-view=false"
})
class ProfileRecommendationStorageTests {
	private static final RecommendationFilter EMPTY_FILTER =
			new RecommendationFilter(null, null, null, null, null, null);

	@Container
	static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
			DockerImageName.parse("pgvector/pgvector:pg17")
					.asCompatibleSubstituteFor("postgres"));

	@Autowired
	private ProfileRecommendationSessionRepository sessions;
	@Autowired
	private ProfileRecommendationEntryRepository entries;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private EntityManagerFactory entityManagerFactory;

	private final LocalDateTime now = LocalDateTime.of(2026, 12, 15, 12, 0);
	private UUID owner;
	private UUID target;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@BeforeEach
	void setUp() {
		owner = profile();
		target = profile();
	}

	@Test
	void roundTripsSessionWithFilter() {
		var filter = new RecommendationFilter(
				" ФПИиКТ ", " ", Set.of(3, 2),
				Set.of(UUID.randomUUID(), UUID.randomUUID()), Set.of(UUID.randomUUID()), null
		);
		var session = newSession(owner, UUID.randomUUID(), now, 1000);
		session.setFilter(filter);
		session.setSnapshotLimited(true);
		sessions.saveAndFlush(session);

		var stored = sessions.findByOwnerProfileIdAndClientRequestId(
				owner, session.getClientRequestId()).orElseThrow();

		assertThat(stored.getId()).isEqualTo(session.getId());
		assertThat(stored.getFilter()).isEqualTo(filter);
		assertThat(stored.getFilter().faculty()).isEqualTo("ФПИиКТ");
		assertThat(stored.getFilter().studyProgram()).isNull();
		assertThat(stored.getPageSize()).isEqualTo(20);
		assertThat(stored.getEntryCount()).isEqualTo(1000);
		assertThat(stored.isSnapshotLimited()).isTrue();
		assertThat(stored.getCreatedAt()).isEqualTo(now);
		assertThat(stored.getExpiresAt()).isEqualTo(now.plusDays(1));
		assertThat(jdbc.queryForObject("""
				SELECT jsonb_typeof(filter -> 'courses')
				FROM profile_recommendation_sessions WHERE id = ?
				""", String.class, session.getId())).isEqualTo("array");
	}

	@Test
	void emptyFilterIsStoredAsObject() {
		var session = session(owner, UUID.randomUUID(), now, 0);

		assertThat(sessions.findById(session.getId()).orElseThrow().getFilter())
				.isEqualTo(EMPTY_FILTER);
		assertThat(jdbc.queryForObject("""
				SELECT jsonb_typeof(filter)
				FROM profile_recommendation_sessions WHERE id = ?
				""", String.class, session.getId())).isEqualTo("object");
	}

	@Test
	void windowReturnsOnlyOwnSessionInOrdinalOrder() {
		var session = session(owner, UUID.randomUUID(), now, 4);
		UUID secondTarget = profile();
		var second = entry(session.getId(), 1, secondTarget);
		var first = entry(session.getId(), 0, target);
		entry(session.getId(), 2, profile());
		entry(session.getId(), 3, profile());
		entry(session(profile(), UUID.randomUUID(), now, 1).getId(), 0, target);

		assertThat(entries.findWindow(session.getId(), 0, 2))
				.extracting(ProfileRecommendationEntry::getId)
				.containsExactly(first.getId(), second.getId());
		assertThat(entries.findWindow(session.getId(), 1, 2)).singleElement()
				.extracting(ProfileRecommendationEntry::getTargetProfileId)
				.isEqualTo(secondTarget);
		assertThat(entries.findWindow(session.getId(), 4, 6)).isEmpty();
	}

	@Test
	void activeSessionsExcludeExpiredAndForeignInEvictionOrder() {
		var first = session(owner, UUID.randomUUID(), now, 0);
		var second = session(owner, UUID.randomUUID(), now, 0);
		var older = session(owner, UUID.randomUUID(), now.minusHours(1), 0);
		session(owner, UUID.randomUUID(), now.minusDays(1), 0);
		session(profile(), UUID.randomUUID(), now, 0);
		List<UUID> tied = Stream.of(first.getId(), second.getId())
				.sorted(Comparator.comparing(UUID::toString))
				.toList();

		assertThat(sessions.findActiveByOwner(owner, now))
				.extracting(ProfileRecommendationSession::getId)
				.containsExactly(older.getId(), tied.getFirst(), tied.getLast());
	}

	@Test
	void requestKeyIsUniqueWithinOwnerOnly() {
		UUID key = UUID.randomUUID();
		session(owner, key, now, 0);

		assertThatThrownBy(() -> session(owner, key, now, 0))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(session(profile(), key, now, 0).getId()).isNotNull();
	}

	@Test
	void ordinalAndTargetAreUniqueWithinSessionOnly() {
		var first = session(owner, UUID.randomUUID(), now, 2);
		entry(first.getId(), 0, target);

		assertThatThrownBy(() -> entry(first.getId(), 1, target))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> entry(first.getId(), 0, profile()))
				.isInstanceOf(DataIntegrityViolationException.class);
		var second = session(owner, UUID.randomUUID(), now, 1);
		assertThat(entry(second.getId(), 0, target).getId()).isNotNull();
	}

	@ParameterizedTest
	@ValueSource(strings = {"page-zero", "page-large", "count-negative", "expiry-equal",
			"expiry-earlier", "missing-owner", "missing-filter"})
	void rejectsInvalidSessions(String invalid) {
		var session = newSession(owner, UUID.randomUUID(), now, 0);
		switch (invalid) {
			case "page-zero" -> session.setPageSize(0);
			case "page-large" -> session.setPageSize(51);
			case "count-negative" -> session.setEntryCount(-1);
			case "expiry-equal" -> session.setExpiresAt(now);
			case "expiry-earlier" -> session.setExpiresAt(now.minusSeconds(1));
			case "missing-owner" -> session.setOwnerProfileId(UUID.randomUUID());
			case "missing-filter" -> session.setFilter(null);
			default -> throw new IllegalArgumentException(invalid);
		}

		assertThatThrownBy(() -> sessions.saveAndFlush(session))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = {"negative-ordinal", "shown-before-delivery",
			"shown-without-delivery", "missing-session", "missing-target"})
	void rejectsInvalidEntries(String invalid) {
		var entry = new ProfileRecommendationEntry();
		entry.setSessionId(session(owner, UUID.randomUUID(), now, 1).getId());
		entry.setTargetProfileId(target);
		switch (invalid) {
			case "negative-ordinal" -> entry.setOrdinal(-1);
			case "shown-before-delivery" -> {
				entry.setFirstDeliveredAt(now);
				entry.setFirstShownAt(now.minusSeconds(1));
			}
			case "shown-without-delivery" -> entry.setFirstShownAt(now);
			case "missing-session" -> entry.setSessionId(UUID.randomUUID());
			case "missing-target" -> entry.setTargetProfileId(UUID.randomUUID());
			default -> throw new IllegalArgumentException(invalid);
		}

		assertThatThrownBy(() -> entries.saveAndFlush(entry))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void deletingSessionRemovesEntriesButPreservesImpressions() {
		var session = session(owner, UUID.randomUUID(), now, 1);
		var entry = entry(session.getId(), 0, target);
		impression(owner, target);

		sessions.deleteById(session.getId());

		assertThat(entries.findById(entry.getId())).isEmpty();
		assertThat(impressionCount(owner)).isEqualTo(1);
	}

	@Test
	void deletingByOwnerRemovesActiveAndExpiredSessionsOfThatOwnerOnly() {
		var active = session(owner, UUID.randomUUID(), now, 1);
		var expired = session(owner, UUID.randomUUID(), now.minusDays(30), 1);
		var activeEntry = entry(active.getId(), 0, target);
		var expiredEntry = entry(expired.getId(), 0, target);
		var foreign = session(target, UUID.randomUUID(), now, 1);
		var foreignEntry = entry(foreign.getId(), 0, owner);

		assertThat(sessions.deleteAllByOwnerProfileId(owner)).isEqualTo(2);

		assertThat(sessions.findAllById(List.of(active.getId(), expired.getId()))).isEmpty();
		assertThat(entries.findAllById(List.of(activeEntry.getId(), expiredEntry.getId())))
				.isEmpty();
		assertThat(sessions.findById(foreign.getId())).isPresent();
		assertThat(entries.findById(foreignEntry.getId())).get()
				.extracting(ProfileRecommendationEntry::getTargetProfileId)
				.isEqualTo(owner);
	}

	@Test
	void physicallyDeletedTargetsLeaveEmptyOrdinals() {
		var session = session(owner, UUID.randomUUID(), now, 3);
		UUID secondTarget = profile();
		UUID retained = profile();
		entry(session.getId(), 0, target);
		entry(session.getId(), 1, secondTarget);
		entry(session.getId(), 2, retained);

		jdbc.update("DELETE FROM profiles WHERE id IN (?, ?)", target, secondTarget);

		assertThat(entries.findWindow(session.getId(), 0, 3))
				.extracting(ProfileRecommendationEntry::getTargetProfileId)
				.containsExactly(null, null, retained);
		assertThat(sessions.findById(session.getId())).get()
				.extracting(ProfileRecommendationSession::getEntryCount).isEqualTo(3);
	}

	@Test
	void windowIsReadWithOneQueryRegardlessOfSize() {
		var session = session(owner, UUID.randomUUID(), now, 50);
		List<UUID> targets = new ArrayList<>();
		for (int ordinal = 0; ordinal < 50; ordinal++) {
			UUID id = profile();
			targets.add(id);
			entry(session.getId(), ordinal, id);
		}
		var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		try {
			for (int size : List.of(1, 50)) {
				statistics.clear();
				assertThat(entries.findWindow(session.getId(), 0, size))
						.extracting(ProfileRecommendationEntry::getTargetProfileId)
						.containsExactlyElementsOf(targets.subList(0, size));
				assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
			}
		} finally {
			statistics.setStatisticsEnabled(false);
		}
	}

	private ProfileRecommendationSession session(
			UUID ownerId, UUID requestId, LocalDateTime created, int count
	) {
		return sessions.saveAndFlush(newSession(ownerId, requestId, created, count));
	}

	private ProfileRecommendationSession newSession(
			UUID ownerId, UUID requestId, LocalDateTime created, int count
	) {
		var session = new ProfileRecommendationSession();
		session.setOwnerProfileId(ownerId);
		session.setClientRequestId(requestId);
		session.setFilter(EMPTY_FILTER);
		session.setPageSize(20);
		session.setEntryCount(count);
		session.setCreatedAt(created);
		session.setExpiresAt(created.plusDays(1));
		return session;
	}

	private ProfileRecommendationEntry entry(UUID sessionId, int ordinal, UUID targetId) {
		var entry = new ProfileRecommendationEntry();
		entry.setSessionId(sessionId);
		entry.setOrdinal(ordinal);
		entry.setTargetProfileId(targetId);
		return entries.saveAndFlush(entry);
	}

	private UUID profile() {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO profiles (id, username, display_name, status, created_at, updated_at)
				VALUES (?, LEFT(MD5(random()::text), 20), 'Person', 'ACTIVE', ?, ?)
				""", id, now, now);
		return id;
	}

	private void impression(UUID sourceId, UUID targetId) {
		jdbc.update("""
				INSERT INTO profile_recommendation_impressions
				(source_profile_id, target_profile_id, shown_at) VALUES (?, ?, ?)
				""", sourceId, targetId, now);
	}

	private Long impressionCount(UUID sourceId) {
		return jdbc.queryForObject("""
				SELECT COUNT(*) FROM profile_recommendation_impressions
				WHERE source_profile_id = ?
				""", Long.class, sourceId);
	}
}
