package ru.itmo.nemat.weezzy.profile;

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
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser.TestProfile;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.itmo.nemat.weezzy.support.ProfilePhotoTestData.insertReadyPhoto;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
class ProfileControllerTests {

	private static final DockerImageName POSTGRES_IMAGE =
			DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres");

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
	private JdbcTemplate jdbcTemplate;

	@DynamicPropertySource
	static void postgresProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@Test
	void authenticatedUserCreatesOwnProfile() throws Exception {
		AuthenticatedTestUser user = AuthenticatedTestUser.register(mockMvc, objectMapper);

		createProfile(user, "Nemat", 2)
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", matchesPattern("/api/profiles/.+")))
				.andExpect(jsonPath("$.displayName").value("Nemat"))
				.andExpect(jsonPath("$.telegram").value("@profile_test"))
				.andExpect(jsonPath("$.course").value(2))
				.andExpect(jsonPath("$.status").value("DRAFT"))
				.andExpect(jsonPath("$.userId").value(user.userId()));
	}

	@Test
	void createProfileRequiresAuthentication() throws Exception {
		mockMvc.perform(post("/api/profiles")
						.contentType(MediaType.APPLICATION_JSON)
						.content(validProfileJson("Anonymous", 2)))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void userCannotCreateSecondProfile() throws Exception {
		AuthenticatedTestUser user = AuthenticatedTestUser.register(mockMvc, objectMapper);
		createProfile(user, "First Profile", 2).andExpect(status().isCreated());

		createProfile(user, "Second Profile", 2)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Profile already exists for user: " + user.userId()));
	}

	@Test
	void createProfileValidatesRequest() throws Exception {
		AuthenticatedTestUser user = AuthenticatedTestUser.register(mockMvc, objectMapper);

		createProfile(user, "", 7)
				.andExpect(status().isBadRequest());
	}

	@Test
	void authenticatedUserCanReadProfileById() throws Exception {
		TestProfile profile = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile("Profile To Fetch");
		AuthenticatedTestUser viewer = AuthenticatedTestUser.register(mockMvc, objectMapper);

		mockMvc.perform(viewer.authorize(get(profile.location())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.displayName").value("Profile To Fetch"))
				.andExpect(jsonPath("$.telegram").doesNotExist())
				.andExpect(jsonPath("$.userId").value(profile.owner().userId()));
	}

	@Test
	void currentUserReadsOwnProfileWithoutProfileId() throws Exception {
		TestProfile profile = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile("My Profile");
		UUID photoId = insertReadyPhoto(
				jdbcTemplate,
				UUID.fromString(profile.id())
		);

		mockMvc.perform(profile.owner().authorize(get("/api/profiles/me")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(profile.id()))
				.andExpect(jsonPath("$.displayName").value("My Profile"))
				.andExpect(jsonPath("$.telegram").value("@authenticated_test"))
				.andExpect(jsonPath("$.photos.length()").value(1))
				.andExpect(jsonPath("$.photos[0].id").value(photoId.toString()))
				.andExpect(jsonPath("$.photos[0].downloadUrl").isNotEmpty());
	}

	@Test
	void getAllProfilesReturnsCreatedProfiles() throws Exception {
		TestProfile profile = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile("Profile In List");

		mockMvc.perform(profile.owner().authorize(get("/api/profiles")))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Profile In List")))
				.andExpect(content().string(not(containsString("@authenticated_test"))));
	}

	@Test
	void matchedProfilesCanReadEachOthersTelegram() throws Exception {
		TestProfile first = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile("Profile Match First");
		TestProfile second = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile("Profile Match Second");
		performVote(first, second, "LIKE");
		performVote(second, first, "LIKE");

		mockMvc.perform(first.owner().authorize(get(second.location())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.telegram").value("@authenticated_test"));
	}

	@Test
	void profileShowsOnlyViewersOwnVote() throws Exception {
		TestProfile viewer = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile("Voting Viewer");
		TestProfile target = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile("Voted Target");
		jdbcTemplate.update(
				"UPDATE profiles SET status = 'ACTIVE' WHERE id = ?",
				UUID.fromString(target.id())
		);
		String username = jdbcTemplate.queryForObject(
				"SELECT username FROM profiles WHERE id = ?",
				String.class,
				UUID.fromString(target.id())
		);

		mockMvc.perform(viewer.owner().authorize(get(target.location())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.myVote").doesNotExist());

		for (String action : new String[]{"PASS", "LIKE"}) {
			performVote(viewer, target, action);
			mockMvc.perform(viewer.owner().authorize(get(target.location())))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.myVote").value(action))
					.andExpect(jsonPath("$.telegram").doesNotExist());
			mockMvc.perform(viewer.owner().authorize(
							get("/api/profiles/by-username/{username}", username)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.myVote").value(action));
		}
		mockMvc.perform(target.owner().authorize(get(viewer.location())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.myVote").doesNotExist());

		mockMvc.perform(viewer.owner().authorize(delete("/api/votes/" + target.id())))
				.andExpect(status().isNoContent());
		mockMvc.perform(viewer.owner().authorize(get(target.location())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.myVote").doesNotExist());
	}

	@Test
	void blockedProfilesCannotReadEachOtherDirectly() throws Exception {
		TestProfile blocker = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile("Profile Blocker");
		TestProfile blocked = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile("Profile Blocked");

		mockMvc.perform(blocker.owner().authorize(post("/api/blocks/" + blocked.id())))
				.andExpect(status().isOk());

		mockMvc.perform(blocker.owner().authorize(get(blocked.location())))
				.andExpect(status().isNotFound());
		mockMvc.perform(blocked.owner().authorize(get(blocker.location())))
				.andExpect(status().isNotFound());
	}

	@Test
	void currentUserUpdatesOwnProfileWithoutProfileId() throws Exception {
		TestProfile profile = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile("Before Update");

		mockMvc.perform(profile.owner().authorize(patch("/api/profiles/me"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "bio": "New bio",
								  "course": 4
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.displayName").value("Before Update"))
				.andExpect(jsonPath("$.bio").value("New bio"))
				.andExpect(jsonPath("$.course").value(4))
				.andExpect(jsonPath("$.status").value("DRAFT"));
	}

	@Test
	void updateProfileValidatesRequest() throws Exception {
		TestProfile profile = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile("Valid Profile");

		mockMvc.perform(profile.owner().authorize(patch("/api/profiles/me"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "",
								  "course": 0
								}
								"""))
				.andExpect(status().isBadRequest());
	}

	@Test
	void currentProfileEndpointsRequireAuthentication() throws Exception {
		mockMvc.perform(get("/api/profiles/me"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(patch("/api/profiles/me")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "bio": "No token"
								}
								"""))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void profileReadEndpointsRequireAuthentication() throws Exception {
		TestProfile profile = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile("Protected Profile");

		mockMvc.perform(get(profile.location()))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/profiles"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void currentProfileReturnsNotFoundWhenUserHasNoProfile() throws Exception {
		AuthenticatedTestUser user = AuthenticatedTestUser.register(mockMvc, objectMapper);

		mockMvc.perform(user.authorize(get("/api/profiles/me")))
				.andExpect(status().isNotFound());
	}

	private org.springframework.test.web.servlet.ResultActions createProfile(
			AuthenticatedTestUser user,
			String displayName,
			int course
	) throws Exception {
		return mockMvc.perform(user.authorize(post("/api/profiles"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(validProfileJson(displayName, course)));
	}

	private String validProfileJson(String displayName, int course) {
		return """
				{
				  "displayName": "%s",
				  "bio": "Backend developer at ITMO",
				  "telegram": "@profile_test",
				  "faculty": "FICT",
				  "studyProgram": "Software Engineering",
				  "course": %d
				}
				""".formatted(displayName, course);
	}

	private void performVote(TestProfile source, TestProfile target, String action)
			throws Exception {
		mockMvc.perform(source.owner().authorize(post("/api/votes/" + target.id()))
					.contentType(MediaType.APPLICATION_JSON)
					.content("""
							{
							  "action": "%s"
							}
							""".formatted(action)))
				.andExpect(status().isOk());
	}
}
