package ru.itmo.nemat.weezzy.recommendation.session;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class ProfileRecommendationMigrationTests {
	@Container
	static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
			DockerImageName.parse("pgvector/pgvector:pg17")
					.asCompatibleSubstituteFor("postgres"));

	@Test
	void upgradesV52PreservingVotesAndImpressions() {
		var source = new DriverManagerDataSource(postgres.getJdbcUrl(),
				postgres.getUsername(), postgres.getPassword());
		Flyway.configure().dataSource(source).target("52").load().migrate();
		var jdbc = new JdbcTemplate(source);
		UUID viewer = profile(jdbc);
		UUID target = profile(jdbc);
		LocalDateTime shownAt = LocalDateTime.of(2026, 12, 14, 12, 0);
		jdbc.update("""
				INSERT INTO profile_recommendation_impressions
				(source_profile_id, target_profile_id, shown_at) VALUES (?, ?, ?)
				""", viewer, target, shownAt);
		jdbc.update("""
				INSERT INTO profile_votes
				(source_profile_id, target_profile_id, action, created_at, updated_at)
				VALUES (?, ?, 'LIKE', ?, ?)
				""", viewer, target, shownAt, shownAt);

		var flyway = Flyway.configure().dataSource(source).target("53").load();
		assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
		flyway.validate();

		assertThat(jdbc.queryForObject("""
				SELECT shown_at FROM profile_recommendation_impressions
				WHERE source_profile_id = ? AND target_profile_id = ?
				""", LocalDateTime.class, viewer, target)).isEqualTo(shownAt);
		assertThat(jdbc.queryForObject("""
				SELECT action FROM profile_votes
				WHERE source_profile_id = ? AND target_profile_id = ?
				""", String.class, viewer, target)).isEqualTo("LIKE");
		assertThat(jdbc.queryForList("""
				SELECT indexname FROM pg_indexes
				WHERE tablename IN ('profile_recommendation_sessions',
					'profile_recommendation_entries', 'profile_recommendation_impressions')
				""", String.class)).contains(
				"uq_profile_recommendation_session_request",
				"uq_profile_recommendation_entry_ordinal",
				"uq_profile_recommendation_entry_target",
				"idx_profile_recommendation_sessions_owner_created",
				"idx_profile_recommendation_sessions_expiry",
				"idx_profile_recommendation_entries_target",
				"idx_profile_recommendation_impressions_retention",
				"idx_profile_recommendation_impressions_source_shown_at");
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM profile_recommendation_sessions", Long.class)).isZero();
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM profile_recommendation_entries", Long.class)).isZero();
	}

	private UUID profile(JdbcTemplate jdbc) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO profiles (id, display_name, status, created_at, updated_at)
				VALUES (?, 'Person', 'ACTIVE', NOW(), NOW())
				""", id);
		return id;
	}
}
