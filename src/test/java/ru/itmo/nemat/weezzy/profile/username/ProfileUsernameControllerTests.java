package ru.itmo.nemat.weezzy.profile.username;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser.TestProfile;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
class ProfileUsernameControllerTests {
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

	@DynamicPropertySource
	static void postgresProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@Test
	void createsProfileWithChosenUsername() throws Exception {
		String username = unique("Nem");

		create(user(), username)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.username").value(username));
	}

	@Test
	void generatesUsernameWhenItIsOmitted() throws Exception {
		TestProfile profile = profile();

		mockMvc.perform(profile.owner().authorize(get("/api/profiles/me")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.username")
						.value(matchesPattern("user_[0-9a-f]{12}")));
	}

	@Test
	void rejectsInvalidReservedAndTakenUsernamesOnCreate() throws Exception {
		String taken = unique("Taken");
		create(user(), taken).andExpect(status().isCreated());
		AuthenticatedTestUser user = user();

		for (String invalid : List.of("ab", "a".repeat(21), "with space", "ник_тут", "@nemat")) {
			create(user, invalid).andExpect(status().isBadRequest());
		}
		create(user, "Ad_min").andExpect(status().isConflict());
		create(user, taken.toUpperCase()).andExpect(status().isConflict());
	}

	@Test
	void limitsUsernameChangesByCooldown() throws Exception {
		TestProfile profile = profile();
		String first = unique("first");
		String second = unique("second");

		rename(profile, first)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.username").value(first));
		rename(profile, first).andExpect(status().isOk());
		rename(profile, second)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message")
						.value(startsWith("Username can be changed again at: ")));

		shiftLastChange(profile, LocalDateTime.now().minusDays(29));
		rename(profile, second).andExpect(status().isConflict());

		shiftLastChange(profile, LocalDateTime.now().minusDays(30).minusMinutes(1));
		rename(profile, second)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.username").value(second));
		rename(profile, unique("third")).andExpect(status().isConflict());
	}

	@Test
	void rejectsInvalidReservedAndTakenUsernamesOnUpdate() throws Exception {
		TestProfile owner = profile();
		TestProfile other = profile();
		String taken = unique("Taken");
		rename(owner, taken).andExpect(status().isOk());

		rename(other, "no").andExpect(status().isBadRequest());
		rename(other, "moderator").andExpect(status().isConflict());
		rename(other, taken.toLowerCase()).andExpect(status().isConflict());
		rename(other, unique("free")).andExpect(status().isOk());
	}

	@Test
	void ownerCanChangeOnlyLetterCase() throws Exception {
		TestProfile profile = profile();
		String username = unique("case");
		rename(profile, username).andExpect(status().isOk());
		shiftLastChange(profile, LocalDateTime.now().minusDays(31));

		rename(profile, username.toUpperCase())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.username").value(username.toUpperCase()));
	}

	@Test
	void concurrentClaimsGiveUsernameToOneProfile() throws Exception {
		TestProfile first = profile();
		TestProfile second = profile();
		String username = unique("race");
		CyclicBarrier barrier = new CyclicBarrier(2);

		try (var executor = Executors.newFixedThreadPool(2)) {
			var firstResult = executor.submit(claim(first, username, barrier));
			var secondResult = executor.submit(claim(second, username, barrier));

			assertThat(List.of(
					firstResult.get(30, TimeUnit.SECONDS),
					secondResult.get(30, TimeUnit.SECONDS)
			)).containsExactlyInAnyOrder(200, 409);
		}
	}

	@Test
	void reportsUsernameAvailability() throws Exception {
		TestProfile owner = profile();
		String username = unique("Avail");
		AuthenticatedTestUser userWithoutProfile = user();
		expectAvailability(userWithoutProfile, username, true);
		rename(owner, username).andExpect(status().isOk());

		expectAvailability(userWithoutProfile, username.toLowerCase(), false);
		expectAvailability(owner.owner(), username, true);
		expectAvailability(userWithoutProfile, "admin", false);
		availability(userWithoutProfile, "no").andExpect(status().isBadRequest());
	}

	@Test
	void findsActiveProfileByUsernameIgnoringCase() throws Exception {
		TestProfile target = activeProfile();
		String username = unique("Find");
		rename(target, username).andExpect(status().isOk());
		activate(target);

		find(user(), username.toUpperCase())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(target.id()))
				.andExpect(jsonPath("$.username").value(username))
				.andExpect(jsonPath("$.telegram").doesNotExist());
	}

	@Test
	void hidesInactiveBlockedAndSanctionedProfilesWithSameError() throws Exception {
		TestProfile viewer = activeProfile();
		TestProfile hidden = activeProfile();
		TestProfile blocked = activeProfile();
		TestProfile blocker = activeProfile();
		TestProfile banned = activeProfile();
		setStatus(hidden, "HIDDEN");
		block(viewer, blocked);
		block(blocker, viewer);
		ban(banned);

		for (TestProfile target : List.of(hidden, blocked, blocker, banned)) {
			expectNotFound(viewer, username(target));
		}
		expectNotFound(viewer, unique("nobody"));
		find(viewer.owner(), "no").andExpect(status().isBadRequest());
	}

	@Test
	void usernameEndpointsRequireAuthentication() throws Exception {
		mockMvc.perform(get("/api/profiles/by-username/nemat"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/profiles/username-availability")
						.param("username", "nemat"))
				.andExpect(status().isUnauthorized());
	}

	private Callable<Integer> claim(
			TestProfile profile,
			String username,
			CyclicBarrier barrier
	) {
		return () -> {
			barrier.await(10, TimeUnit.SECONDS);
			return rename(profile, username).andReturn().getResponse().getStatus();
		};
	}

	private AuthenticatedTestUser user() throws Exception {
		return AuthenticatedTestUser.register(mockMvc, objectMapper);
	}

	private TestProfile profile() throws Exception {
		return user().createProfile("Person");
	}

	private TestProfile activeProfile() throws Exception {
		TestProfile profile = profile();
		activate(profile);
		return profile;
	}

	private ResultActions create(AuthenticatedTestUser user, String username)
			throws Exception {
		return mockMvc.perform(user.authorize(post("/api/profiles"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"displayName": "Person", "username": "%s"}
						""".formatted(username)));
	}

	private ResultActions rename(TestProfile profile, String username) throws Exception {
		return mockMvc.perform(profile.owner().authorize(patch("/api/profiles/me"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"username": "%s"}
						""".formatted(username)));
	}

	private ResultActions find(AuthenticatedTestUser viewer, String username)
			throws Exception {
		return mockMvc.perform(viewer.authorize(
				get("/api/profiles/by-username/{username}", username)));
	}

	private void expectNotFound(TestProfile viewer, String username) throws Exception {
		find(viewer.owner(), username)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Profile not found: @" + username));
	}

	private ResultActions availability(AuthenticatedTestUser user, String username)
			throws Exception {
		return mockMvc.perform(user.authorize(get("/api/profiles/username-availability"))
				.param("username", username));
	}

	private void expectAvailability(
			AuthenticatedTestUser user,
			String username,
			boolean available
	) throws Exception {
		availability(user, username)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.username").value(username))
				.andExpect(jsonPath("$.available").value(available));
	}

	private void block(TestProfile source, TestProfile target) throws Exception {
		mockMvc.perform(source.owner().authorize(post("/api/blocks/" + target.id())))
				.andExpect(status().isOk());
	}

	private void ban(TestProfile profile) {
		UUID userId = UUID.fromString(profile.owner().userId());
		jdbc.update("""
				INSERT INTO account_sanctions
				(id, target_user_id, type, status, reason, created_by_user_id,
				 created_at, updated_at)
				VALUES (?, ?, 'PERMANENT_BAN', 'ACTIVE', 'Test', ?, NOW(), NOW())
				""", UUID.randomUUID(), userId, userId);
	}

	private void activate(TestProfile profile) {
		setStatus(profile, "ACTIVE");
	}

	private void setStatus(TestProfile profile, String status) {
		jdbc.update("UPDATE profiles SET status = ? WHERE id = ?",
				status, UUID.fromString(profile.id()));
	}

	private void shiftLastChange(TestProfile profile, LocalDateTime changedAt) {
		jdbc.update("UPDATE profiles SET username_changed_at = ? WHERE id = ?",
				changedAt, UUID.fromString(profile.id()));
	}

	private String username(TestProfile profile) {
		return jdbc.queryForObject("SELECT username FROM profiles WHERE id = ?",
				String.class, UUID.fromString(profile.id()));
	}

	private String unique(String prefix) {
		return prefix + "_" + UUID.randomUUID().toString().substring(0, 8);
	}
}
