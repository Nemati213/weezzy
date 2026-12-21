package ru.itmo.nemat.weezzy.profile.username;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
class UsernameMigrationTests {
	@Container
	static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
			DockerImageName.parse("pgvector/pgvector:pg17")
					.asCompatibleSubstituteFor("postgres"));

	@Test
	void upgradesV54GeneratingUsernamesForExistingProfiles() {
		var source = new DriverManagerDataSource(postgres.getJdbcUrl(),
				postgres.getUsername(), postgres.getPassword());
		Flyway.configure().dataSource(source).target("54").load().migrate();
		var jdbc = new JdbcTemplate(source);
		UUID active = profile(jdbc, "ACTIVE");
		UUID draft = profile(jdbc, "DRAFT");
		UUID deleted = profile(jdbc, "DELETED");

		var flyway = Flyway.configure().dataSource(source).target("55").load();
		assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
		flyway.validate();

		assertThat(List.of(username(jdbc, active), username(jdbc, draft)))
				.doesNotHaveDuplicates()
				.allMatch(username -> username.matches("user_[0-9a-f]{12}"));
		assertThat(username(jdbc, deleted)).isNull();
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM profiles WHERE username_changed_at IS NOT NULL",
				Long.class)).isZero();

		rename(jdbc, active, "Nemat");
		assertThatThrownBy(() -> rename(jdbc, draft, "nEMAT"))
				.isInstanceOf(DuplicateKeyException.class);
		assertThatThrownBy(() -> rename(jdbc, draft, "no spaces"))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> rename(jdbc, draft, null))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	private UUID profile(JdbcTemplate jdbc, String status) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO profiles (id, display_name, status, created_at, updated_at)
				VALUES (?, 'Person', ?, NOW(), NOW())
				""", id, status);
		return id;
	}

	private String username(JdbcTemplate jdbc, UUID id) {
		return jdbc.queryForObject("SELECT username FROM profiles WHERE id = ?",
				String.class, id);
	}

	private void rename(JdbcTemplate jdbc, UUID id, String username) {
		jdbc.update("UPDATE profiles SET username = ? WHERE id = ?", username, id);
	}
}
