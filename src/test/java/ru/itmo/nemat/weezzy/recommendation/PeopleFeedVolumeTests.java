package ru.itmo.nemat.weezzy.recommendation;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import ru.itmo.nemat.weezzy.recommendation.cleanup.ProfileRecommendationCleanupBatchService;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationFilter;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationSessionItemResponse;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationSessionPageResponse;
import ru.itmo.nemat.weezzy.recommendation.impression.ProfileRecommendationSessionImpressionService;
import ru.itmo.nemat.weezzy.recommendation.page.ProfileRecommendationPageService;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionResult;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionService;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("volume")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@SpringBootTest(properties = {
		"app.lunch.matching.enabled=false", "app.lunch.lifecycle.enabled=false",
		"spring.jpa.open-in-view=false"
})
class PeopleFeedVolumeTests {
	private static final int PROFILES = 20_000;
	private static final int SNAPSHOT = 1000;
	private static final int HISTORY_PROFILES = 2000;
	private static final int HISTORY_PER_PROFILE = 500;
	private static final int VOTES_PER_PROFILE = 100;
	private static final int EXPIRED_SESSIONS = 200;
	private static final List<String> LARGE = List.of(
			"profile_recommendation_entries", "profile_recommendation_impressions",
			"profile_votes", "profile_interaction_events");
	private static final List<String> PAGE_TABLES = List.of(
			"profiles", "profile_skills", "profile_interests", "profile_goals",
			"profile_photos", "profile_blocks", "profile_matches", "users");

	static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
			DockerImageName.parse("pgvector/pgvector:pg17")
					.asCompatibleSubstituteFor("postgres"));

	static {
		postgres.start();
	}

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private DataSource dataSource;
	@Autowired
	private EntityManagerFactory entityManagerFactory;
	@Autowired
	private ProfileRecommendationSessionService sessions;
	@Autowired
	private ProfileRecommendationPageService pages;
	@Autowired
	private ProfileRecommendationSessionImpressionService impressions;
	@Autowired
	private ProfileRecommendationCleanupBatchService cleanup;

	private final Map<String, String> report = new LinkedHashMap<>();
	private UUID viewer;
	private UUID sessionId;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@BeforeAll
	void seed() {
		var pool = (HikariDataSource) dataSource;
		pool.getHikariConfigMXBean().setMinimumIdle(1);
		pool.getHikariConfigMXBean().setMaximumPoolSize(1);
		pool.getHikariPoolMXBean().softEvictConnections();
		long started = System.nanoTime();
		jdbc.update("""
				INSERT INTO users (id, email, password_hash, role, created_at, email_verified_at)
				SELECT md5('user' || n)::uuid, 'volume-' || n || '@itmo.ru', 'x', 'USER',
				       now() - interval '60 days', now() - interval '60 days'
				FROM generate_series(1, ?) n
				""", PROFILES);
		jdbc.update("""
				INSERT INTO profiles
				(id, username, display_name, course, created_at, updated_at, status, user_id)
				SELECT md5('profile' || n)::uuid, LEFT(MD5(random()::text), 20), 'Volume ' || n, n % 6 + 1, now(), now(),
				       'ACTIVE', md5('user' || n)::uuid
				FROM generate_series(1, ?) n
				""", PROFILES);
		jdbc.update("""
				INSERT INTO profile_photos
				(id, profile_id, object_key, content_type, size_bytes, is_avatar, status)
				SELECT md5('photo' || n)::uuid, md5('profile' || n)::uuid, 'volume/' || n,
				       'image/jpeg', 100, TRUE, 'READY'
				FROM generate_series(1, ?) n
				""", PROFILES);
		seedSignals();
		viewer = jdbc.queryForObject("SELECT md5('profile1')::uuid", UUID.class);
		jdbc.update("""
				INSERT INTO profile_votes
				(source_profile_id, target_profile_id, action, created_at, updated_at)
				SELECT md5('profile' || u)::uuid, md5('profile' || (u + t * 7))::uuid,
				       CASE WHEN t % 3 = 0 THEN 'PASS' ELSE 'LIKE' END, now(), now()
				FROM generate_series(1, ?) u CROSS JOIN generate_series(1, ?) t
				""", HISTORY_PROFILES, VOTES_PER_PROFILE);
		jdbc.update("""
				INSERT INTO profile_blocks
				SELECT md5('profile' || n)::uuid, md5('profile' || (n + 5))::uuid, now()
				FROM generate_series(1, 5000) n
				""");
		jdbc.update("""
				INSERT INTO profile_recommendation_impressions
				(source_profile_id, target_profile_id, shown_at)
				SELECT md5('profile' || u)::uuid, md5('profile' || (u + t))::uuid,
				       now() - (t % 10) * interval '1 day' - u * interval '1 second'
				FROM generate_series(1, ?) u CROSS JOIN generate_series(1, ?) t
				""", HISTORY_PROFILES, HISTORY_PER_PROFILE);
		jdbc.update("""
				INSERT INTO profile_recommendation_sessions
				(id, owner_profile_id, client_request_id, filter, page_size, entry_count,
				 snapshot_limited, created_at, expires_at)
				SELECT md5('expired' || s)::uuid, md5('profile' || (s + 1))::uuid,
				       gen_random_uuid(), '{}'::jsonb, 20, ?, TRUE,
				       now() - interval '3 days', now() - interval '2 days'
				FROM generate_series(1, ?) s
				""", SNAPSHOT, EXPIRED_SESSIONS);
		jdbc.update("""
				INSERT INTO profile_recommendation_entries
				(id, session_id, ordinal, target_profile_id)
				SELECT gen_random_uuid(), md5('expired' || s)::uuid, o,
				       md5('profile' || (o + 1000))::uuid
				FROM generate_series(1, ?) s CROSS JOIN generate_series(0, ? - 1) o
				""", EXPIRED_SESSIONS, SNAPSHOT);
		jdbc.execute("ANALYZE");
		record("seed", millis(started) + " ms");
	}

	@Test
	@Order(1)
	void snapshotIsLimitedAndCreationIsFast() {
		List<UUID> excluded = jdbc.queryForList("""
				SELECT target_profile_id FROM profile_votes WHERE source_profile_id = ?
				UNION SELECT target_profile_id FROM profile_recommendation_impressions
				WHERE source_profile_id = ? AND shown_at >= now() - interval '6 days'
				""", UUID.class, viewer, viewer);
		ProfileRecommendationSessionResult cold = create("cold", null);
		sessionId = cold.sessionId();

		assertThat(cold.entryCount()).isEqualTo(SNAPSHOT);
		assertThat(cold.snapshotLimited()).isTrue();
		assertThat(jdbc.queryForList("""
				SELECT target_profile_id FROM profile_recommendation_entries
				WHERE session_id = ?
				""", UUID.class, sessionId))
				.hasSize(SNAPSHOT).doesNotContain(viewer)
				.doesNotContainAnyElementsOf(excluded);
		record("entry bytes (incl. indexes)", String.valueOf(jdbc.queryForObject("""
				SELECT pg_total_relation_size('profile_recommendation_entries')
				       / (SELECT COUNT(*) FROM profile_recommendation_entries)
				""", Long.class)));

		var filter = new RecommendationFilter(null, null, Set.of(2, 3), null, null, null);
		assertThat(create("with course filter", filter).entryCount()).isEqualTo(SNAPSHOT);
	}

	@Test
	@Order(2)
	void everyPageCostsTheSameInBothDirections() {
		var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		try {
			RecommendationSessionPageResponse page = null;
			String cursor = null;
			long queries = -1;
			long slowest = 0;
			long total = 0;
			int count = 0;
			var before = scans();
			do {
				statistics.clear();
				long started = System.nanoTime();
				page = pages.findForProfile(viewer, sessionId, cursor);
				long elapsed = millis(started);
				long statements = statistics.getPrepareStatementCount();
				assertThat(queries < 0 || statements == queries).isTrue();
				queries = statements;
				assertThat(page.items()).hasSize(20);
				if (count++ > 0) {
					slowest = Math.max(slowest, elapsed);
					total += elapsed;
				}
				cursor = page.nextCursor();
			} while (cursor != null);
			assertThat(count).isEqualTo(SNAPSHOT / 20);
			record("page read forward", "avg " + total / (count - 1)
					+ " ms, max " + slowest + " ms, pages " + count);

			long started = System.nanoTime();
			int back = 0;
			while (page.previousCursor() != null) {
				page = pages.findForProfile(viewer, sessionId, page.previousCursor());
				back++;
			}
			record("page read backward", "avg " + millis(started) / back + " ms");
			var scanned = delta(before, scans());
			record("page read JPA statements", String.valueOf(queries));
			record("page read seq scans", scanned.toString());
			assertThat(scanned).doesNotContainKeys(LARGE.toArray(String[]::new));
			assertThat(scanned).doesNotContainKeys(PAGE_TABLES.toArray(String[]::new));
			assertThat(slowest).isLessThan(1000);
		} finally {
			statistics.setStatisticsEnabled(false);
		}
	}

	@Test
	@Order(3)
	void impressionBatchDoesNotScanTables() {
		UUID session = sessions.createForProfile(viewer, UUID.randomUUID(), 50, null)
				.sessionId();
		var entries = pages.findForProfile(viewer, session, null).items().stream()
				.map(RecommendationSessionItemResponse::entryId).toList();
		var before = scans();
		time("impressions x50", () -> {
			impressions.recordForProfile(viewer, session, entries);
			return null;
		});
		time("impressions x50 repeated", () -> {
			impressions.recordForProfile(viewer, session, entries);
			return null;
		});
		var scanned = delta(before, scans());
		record("impressions seq scans", scanned.toString());
		assertThat(scanned).doesNotContainKeys(LARGE.toArray(String[]::new));
		assertThat(scanned).doesNotContainKeys(PAGE_TABLES.toArray(String[]::new));
	}

	@Test
	@Order(4)
	void creationStaysFastWithEviction() {
		long total = 0;
		long slowest = 0;
		for (int index = 0; index < 10; index++) {
			long started = System.nanoTime();
			sessions.createForProfile(viewer, UUID.randomUUID(), 20, null);
			long elapsed = millis(started);
			total += elapsed;
			slowest = Math.max(slowest, elapsed);
		}
		record("create session warm", "avg " + total / 10 + " ms, max " + slowest + " ms");
		var before = scans();
		sessions.createForProfile(viewer, UUID.randomUUID(), 20, null);
		var scanned = delta(before, scans());
		record("create session seq scans", scanned.toString());

		assertThat(scanned).doesNotContainKeys(
				"profile_recommendation_entries", "profile_recommendation_impressions",
				"profile_votes");
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM profile_recommendation_sessions WHERE owner_profile_id = ?
				""", Long.class, viewer)).isEqualTo(10);
		assertThat(slowest).isLessThan(5000);
	}

	@Test
	@Order(5)
	void cleanupBatchesDoNotScanTables() {
		LocalDateTime now = LocalDateTime.now();
		for (int size : List.of(500, 5000, 20_000)) {
			var before = scans();
			long started = System.nanoTime();
			var result = cleanup.deleteBatch(now, now.minusDays(7), size);
			long elapsed = millis(started);
			var scanned = delta(before, scans());
			record("cleanup batch " + size, elapsed + " ms, " + result
					+ ", seq scans " + scanned);
			assertThat(result.entries()).isEqualTo(size);
			assertThat(result.impressions()).isEqualTo(size);
			assertThat(scanned).doesNotContainKeys(LARGE.toArray(String[]::new));
		}
		System.out.println("VOLUME REPORT " + report);
	}

	private void seedSignals() {
		jdbc.update("""
				INSERT INTO skills (id, name, created_at)
				SELECT md5('skill' || k)::uuid, 'Volume skill ' || k, now()
				FROM generate_series(1, 300) k
				""");
		jdbc.update("""
				INSERT INTO interests (id, name, created_at)
				SELECT md5('interest' || k)::uuid, 'Volume interest ' || k, now()
				FROM generate_series(1, 200) k
				""");
		jdbc.update("""
				INSERT INTO profile_skills (profile_id, skill_id, created_at)
				SELECT md5('profile' || n)::uuid,
				       md5('skill' || ((n * 7 + j * 13) % 300 + 1))::uuid, now()
				FROM generate_series(1, ?) n CROSS JOIN generate_series(1, 5) j
				""", PROFILES);
		jdbc.update("""
				INSERT INTO profile_interests (profile_id, interest_id, created_at)
				SELECT md5('profile' || n)::uuid,
				       md5('interest' || ((n * 11 + j * 17) % 200 + 1))::uuid, now()
				FROM generate_series(1, ?) n CROSS JOIN generate_series(1, 5) j
				""", PROFILES);
		jdbc.update("""
				INSERT INTO profile_goals (profile_id, goal_id, created_at)
				SELECT md5('profile' || n)::uuid, goal.id, now()
				FROM generate_series(1, ?) n
				JOIN (SELECT id, row_number() OVER (ORDER BY id) - 1 AS position,
				             COUNT(*) OVER () AS total FROM goals) goal
				    ON goal.position IN (n % goal.total, (n + 1) % goal.total)
				""", PROFILES);
		jdbc.update("""
				INSERT INTO profile_skills (profile_id, skill_id, created_at)
				SELECT md5('profile1')::uuid, md5('skill' || k)::uuid, now()
				FROM generate_series(1, 10) k ON CONFLICT DO NOTHING
				""");
		jdbc.update("""
				INSERT INTO profile_interests (profile_id, interest_id, created_at)
				SELECT md5('profile1')::uuid, md5('interest' || k)::uuid, now()
				FROM generate_series(1, 10) k ON CONFLICT DO NOTHING
				""");
	}

	private ProfileRecommendationSessionResult create(
			String name,
			RecommendationFilter filter
	) {
		return time("create session " + name, () -> sessions
				.createForProfile(viewer, UUID.randomUUID(), 20, filter));
	}

	private Map<String, Long> scans() {
		jdbc.queryForObject("SELECT pg_stat_force_next_flush()", Object.class);
		jdbc.queryForObject("SELECT pg_stat_clear_snapshot()", Object.class);
		Map<String, Long> result = new LinkedHashMap<>();
		jdbc.query("""
				SELECT relname, COALESCE(seq_tup_read, 0) FROM pg_stat_user_tables
				ORDER BY relname
				""", row -> {
			result.put(row.getString(1), row.getLong(2));
		});
		return result;
	}

	private Map<String, Long> delta(Map<String, Long> before, Map<String, Long> after) {
		Map<String, Long> result = new LinkedHashMap<>();
		after.forEach((table, rows) -> {
			long diff = rows - before.getOrDefault(table, 0L);
			if (diff > 0) {
				result.put(table, diff);
			}
		});
		return result;
	}

	private <T> T time(String name, Supplier<T> action) {
		long started = System.nanoTime();
		T value = action.get();
		record(name, millis(started) + " ms");
		return value;
	}

	private void record(String name, String value) {
		report.put(name, value);
		System.out.println("VOLUME " + name + ": " + value);
	}

	private static long millis(long started) {
		return (System.nanoTime() - started) / 1_000_000;
	}
}
