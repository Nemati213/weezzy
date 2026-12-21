package ru.itmo.nemat.weezzy.recommendation;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import ru.itmo.nemat.weezzy.moderation.sanction.AccountSanction;
import ru.itmo.nemat.weezzy.moderation.sanction.AccountSanctionRepository;
import ru.itmo.nemat.weezzy.moderation.sanction.AccountSanctionType;
import ru.itmo.nemat.weezzy.recommendation.page.ProfileRecommendationCursorCodec;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser.TestProfile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.itmo.nemat.weezzy.support.ProfilePhotoTestData.insertReadyPhoto;

@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(properties = {
		"app.lunch.matching.enabled=false", "app.lunch.lifecycle.enabled=false",
		"spring.jpa.open-in-view=false",
		"app.recommendation.session.max-active-per-profile=3"
})
class RecommendationSessionControllerTests {
	private static final String BASE = "/api/recommendations/me/sessions";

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
	@Autowired
	private ProfileRecommendationCursorCodec cursors;
	@Autowired
	private AccountSanctionRepository sanctions;
	@MockitoBean
	private Clock clock;

	private TestProfile viewer;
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
		viewer = register();
		skill = UUID.randomUUID();
		jdbc.update("INSERT INTO skills (id, name, created_at) VALUES (?, ?, ?)",
				skill, "Skill " + skill, now);
		linkSkill(UUID.fromString(viewer.id()));
	}

	@Test
	void createsFirstPageForProfileFromJwtWithoutContacts() throws Exception {
		UUID person = candidates(1, 2).getFirst();
		UUID photo = insertReadyPhoto(jdbc, person);

		var result = create(viewer, body(UUID.randomUUID(), 20))
				.andExpect(status().isCreated())
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
				.andExpect(jsonPath("$.pageSize").value(20))
				.andExpect(jsonPath("$.entryCount").value(1))
				.andExpect(jsonPath("$.snapshotLimited").value(false))
				.andExpect(jsonPath("$.items", hasSize(1)))
				.andExpect(jsonPath("$.items[0].profile.id").value(person.toString()))
				.andExpect(jsonPath("$.items[0].profile.photos[0].id").value(photo.toString()))
				.andExpect(jsonPath("$.items[0].score").value(3))
				.andExpect(jsonPath("$.items[0].matchedSkills[0]").value("Skill " + skill))
				.andExpect(jsonPath("$.items[0].reason.scoreBreakdown.skills").value(3))
				.andExpect(jsonPath("$.items[0].reason.matchedCounts.skills").value(1))
				.andExpect(jsonPath("$.items[0].myVote").isEmpty())
				.andExpect(jsonPath("$.items[0].matched").value(false))
				.andExpect(jsonPath("$.pageCursor").isString())
				.andExpect(jsonPath("$.nextCursor").isEmpty())
				.andExpect(jsonPath("$.previousCursor").isEmpty());

		var response = result.andReturn().getResponse();
		JsonNode page = json(result);
		String session = page.path("sessionId").asText();
		assertThat(response.getHeader(HttpHeaders.LOCATION)).isEqualTo(BASE + "/" + session);
		assertThat(response.getContentAsString())
				.doesNotContain("\"telegram\"", "\"email\"", "\"clientRequestId\"");
		assertThat(jdbc.queryForObject("""
				SELECT owner_profile_id FROM profile_recommendation_sessions WHERE id = ?
				""", UUID.class, UUID.fromString(session)))
				.isEqualTo(UUID.fromString(viewer.id()));

		var read = read(viewer, session, null)
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")));
		assertThat(json(read).path("items").get(0).path("entryId"))
				.isEqualTo(page.path("items").get(0).path("entryId"));
		assertThat(impressionCount()).isZero();
	}

	@Test
	void ignoresOwnerPassedInBody() throws Exception {
		TestProfile other = register();

		create(viewer, """
				{"clientRequestId":"%s","ownerProfileId":"%s","profileId":"%s"}
				""".formatted(UUID.randomUUID(), other.id(), other.id()));

		assertThat(sessionCount(other)).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = {"", ",\"pageSize\":null,\"filter\":null", ",\"filter\":{}"})
	void defaultsPageSizeAndFilter(String suffix) throws Exception {
		candidates(1, 2);

		create(viewer, "{\"clientRequestId\":\"" + UUID.randomUUID() + "\"" + suffix + "}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.pageSize").value(20))
				.andExpect(jsonPath("$.items", hasSize(1)));
	}

	@Test
	void profileWithoutSignalsGetsEmptySession() throws Exception {
		candidates(1, 2);
		TestProfile empty = register();

		create(empty, body(UUID.randomUUID(), 50))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.pageSize").value(50))
				.andExpect(jsonPath("$.entryCount").value(0))
				.andExpect(jsonPath("$.items").isEmpty())
				.andExpect(jsonPath("$.nextCursor").isEmpty())
				.andExpect(jsonPath("$.previousCursor").isEmpty());
	}

	@Test
	void appliesFilterFromBody() throws Exception {
		candidates(1, 2);
		UUID third = candidates(1, 3).getFirst();

		create(viewer, body(UUID.randomUUID(), 20, "{\"courses\":[3]}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.items", hasSize(1)))
				.andExpect(jsonPath("$.items[0].profile.id").value(third.toString()));
	}

	@ParameterizedTest
	@ValueSource(ints = {-1, 0, 51})
	void rejectsOutOfRangePageSize(int pageSize) throws Exception {
		create(viewer, body(UUID.randomUUID(), pageSize))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.message", containsString("pageSize")));
		assertThat(sessionCount(viewer)).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{\"courses\":[0]}", "{\"courses\":[7]}", "{\"courses\":[null]}",
			"{\"courses\":[\"second\"]}", "{\"skillIds\":[\"invalid\"]}",
			"{\"goalIds\":[null]}", "[]"
	})
	void rejectsInvalidFilter(String filter) throws Exception {
		create(viewer, body(UUID.randomUUID(), 20, filter))
				.andExpect(status().isBadRequest());
		assertThat(sessionCount(viewer)).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"clientRequestId\":null}",
			"{\"clientRequestId\":\"invalid\"}", "null", "{", ""})
	void rejectsMissingKeyOrMalformedBody(String body) throws Exception {
		create(viewer, body).andExpect(status().isBadRequest());
		assertThat(sessionCount(viewer)).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "Bearer invalid"})
	void bothEndpointsRequireValidJwt(String authorization) throws Exception {
		mockMvc.perform(post(BASE).header(HttpHeaders.AUTHORIZATION, authorization)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body(UUID.randomUUID(), 20)))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get(BASE + "/" + UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, authorization))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void userWithoutProfileGetsNotFound() throws Exception {
		var user = AuthenticatedTestUser.register(mockMvc, objectMapper);

		mockMvc.perform(user.authorize(post(BASE))
						.contentType(MediaType.APPLICATION_JSON)
						.content(body(UUID.randomUUID(), 20)))
				.andExpect(status().isNotFound());
		mockMvc.perform(user.authorize(get(BASE + "/" + UUID.randomUUID())))
				.andExpect(status().isNotFound());
	}

	@Test
	void movesForwardBackwardAndRestoresByPageCursor() throws Exception {
		List<UUID> people = candidates(3, 2);

		var first = json(create(viewer, body(UUID.randomUUID(), 1)));
		String session = first.path("sessionId").asText();
		var second = json(read(viewer, session, first.path("nextCursor").asText()));
		var last = json(read(viewer, session, second.path("nextCursor").asText()));

		assertThat(List.of(target(first), target(second), target(last)))
				.containsExactlyElementsOf(people);
		assertThat(first.path("previousCursor").isNull()).isTrue();
		assertThat(last.path("nextCursor").isNull()).isTrue();
		assertThat(json(read(viewer, session, last.path("previousCursor").asText())))
				.isEqualTo(second);
		assertThat(json(read(viewer, session, second.path("previousCursor").asText())))
				.isEqualTo(first);
		assertThat(json(read(viewer, session, second.path("pageCursor").asText())))
				.isEqualTo(second);
	}

	@Test
	void votedProfileStaysOnItsPageAndShowsCurrentVote() throws Exception {
		List<UUID> people = candidates(2, 2);
		var first = json(create(viewer, body(UUID.randomUUID(), 1)));
		String session = first.path("sessionId").asText();

		mockMvc.perform(viewer.owner().authorize(
						post("/api/votes/" + people.getFirst()))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"action\":\"LIKE\"}"))
				.andExpect(status().isOk());
		var second = json(read(viewer, session, first.path("nextCursor").asText()));
		String back = second.path("previousCursor").asText();
		read(viewer, session, back).andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].profile.id")
						.value(people.getFirst().toString()))
				.andExpect(jsonPath("$.items[0].myVote").value("LIKE"));

		mockMvc.perform(viewer.owner().authorize(
						delete("/api/votes/" + people.getFirst())))
				.andExpect(status().isNoContent());
		assertThat(json(read(viewer, session, back))).isEqualTo(first);
	}

	@Test
	void retryReturnsCurrentFirstPageWithoutExtendingSessionOrRebuildingOrder()
			throws Exception {
		UUID person = candidates(1, 2).getFirst();
		UUID key = UUID.randomUUID();
		var first = json(create(viewer, body(key, 1)).andExpect(status().isCreated()));
		String session = first.path("sessionId").asText();
		jdbc.update("UPDATE profiles SET status = 'HIDDEN' WHERE id = ?", person);
		candidates(1, 2);
		setTime(now.plusHours(1));

		create(viewer, body(key, 1)).andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.LOCATION, BASE + "/" + session))
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
				.andExpect(jsonPath("$.sessionId").value(session))
				.andExpect(jsonPath("$.createdAt").value(first.path("createdAt").asText()))
				.andExpect(jsonPath("$.expiresAt").value(first.path("expiresAt").asText()))
				.andExpect(jsonPath("$.pageCursor").value(first.path("pageCursor").asText()))
				.andExpect(jsonPath("$.items").isEmpty());
		assertThat(sessionCount(viewer)).isEqualTo(1);
	}

	@Test
	void reusedKeyConflictsOnDifferentParametersButIsIndependentPerProfile()
			throws Exception {
		UUID key = UUID.randomUUID();
		var first = json(create(viewer, body(key, 20, "{\"courses\":[2,3]}"))
				.andExpect(status().isCreated()));

		create(viewer, body(key, 20, "{\"courses\":[3,2],\"faculty\":\" \"}"))
				.andExpect(status().isOk());
		create(viewer, body(key, 1, "{\"courses\":[2,3]}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409));
		create(viewer, body(key, 20)).andExpect(status().isConflict());
		var independent = json(create(register(), body(key, 1))
				.andExpect(status().isCreated()));

		assertThat(independent.path("sessionId")).isNotEqualTo(first.path("sessionId"));
		assertThat(sessionCount(viewer)).isEqualTo(1);
	}

	@Test
	void hidesForeignAndMissingSessionsBeforeCheckingCursor() throws Exception {
		String session = json(create(viewer, body(UUID.randomUUID(), 20)))
				.path("sessionId").asText();

		read(register(), session, "invalid").andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404));
		read(viewer, UUID.randomUUID().toString(), "invalid")
				.andExpect(status().isNotFound());
		read(viewer, session, cursors.encode(UUID.randomUUID(), 0))
				.andExpect(status().isBadRequest());
		read(viewer, "not-a-uuid", null).andExpect(status().isBadRequest());
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "invalid", "oversized", "unaligned", "out-of-range"})
	void rejectsInvalidCursor(String input) throws Exception {
		String session = json(create(viewer, body(UUID.randomUUID(), 20)))
				.path("sessionId").asText();
		String cursor = switch (input) {
			case "oversized" -> "A".repeat(513);
			case "unaligned" -> cursors.encode(UUID.fromString(session), 1);
			case "out-of-range" -> cursors.encode(UUID.fromString(session), 20);
			default -> input;
		};

		read(viewer, session, cursor).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400));
	}

	@Test
	void expiredSessionReturnsNotFoundOnReadAndRetry() throws Exception {
		UUID key = UUID.randomUUID();
		String session = json(create(viewer, body(key, 20))).path("sessionId").asText();
		setTime(now.plusDays(1));

		read(viewer, session, null).andExpect(status().isNotFound());
		create(viewer, body(key, 20)).andExpect(status().isNotFound());
		assertThat(sessionCount(viewer)).isEqualTo(1);
	}

	@Test
	void evictedSessionReturnsNotFound() throws Exception {
		String session = json(create(viewer, body(UUID.randomUUID(), 20)))
				.path("sessionId").asText();
		for (int index = 1; index <= 3; index++) {
			setTime(now.plusMinutes(index));
			create(viewer, body(UUID.randomUUID(), 20)).andExpect(status().isCreated());
		}

		read(viewer, session, null).andExpect(status().isNotFound());
		assertThat(sessionCount(viewer)).isEqualTo(3);
	}

	@Test
	void sanctionForbidsBothEndpointsAndRetry() throws Exception {
		UUID key = UUID.randomUUID();
		String session = json(create(viewer, body(key, 20))).path("sessionId").asText();
		UUID userId = UUID.fromString(viewer.owner().userId());
		var sanction = new AccountSanction();
		sanction.setTargetUserId(userId);
		sanction.setCreatedByUserId(userId);
		sanction.setType(AccountSanctionType.PERMANENT_BAN);
		sanction.setReason("Test");
		sanctions.saveAndFlush(sanction);

		read(viewer, session, null).andExpect(status().isForbidden());
		create(viewer, body(key, 20)).andExpect(status().isForbidden());
		create(viewer, body(UUID.randomUUID(), 20)).andExpect(status().isForbidden());
		assertThat(sessionCount(viewer)).isEqualTo(1);
	}

	private TestProfile register() throws Exception {
		return AuthenticatedTestUser.register(mockMvc, objectMapper).createProfile("Viewer");
	}

	private ResultActions create(TestProfile profile, String body) throws Exception {
		return mockMvc.perform(profile.owner().authorize(post(BASE))
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions read(TestProfile profile, String session, String cursor)
			throws Exception {
		var request = get(BASE + "/" + session);
		if (cursor != null) {
			request.param("cursor", cursor);
		}
		return mockMvc.perform(profile.owner().authorize(request));
	}

	private JsonNode json(ResultActions result) throws Exception {
		return objectMapper.readTree(
				result.andReturn().getResponse().getContentAsString());
	}

	private UUID target(JsonNode page) {
		return UUID.fromString(
				page.path("items").get(0).path("profile").path("id").asText());
	}

	private String body(UUID key, int pageSize) {
		return "{\"clientRequestId\":\"%s\",\"pageSize\":%d}".formatted(key, pageSize);
	}

	private String body(UUID key, int pageSize, String filter) {
		return "{\"clientRequestId\":\"%s\",\"pageSize\":%d,\"filter\":%s}"
				.formatted(key, pageSize, filter);
	}

	private List<UUID> candidates(int count, int course) {
		List<UUID> ids = new ArrayList<>();
		for (int index = 0; index < count; index++) {
			UUID id = UUID.randomUUID();
			jdbc.update("""
					INSERT INTO profiles
					(id, username, display_name, telegram, course, status, created_at, updated_at)
					VALUES (?, LEFT(MD5(random()::text), 20), 'Person', '@person', ?, 'ACTIVE', ?, ?)
					""", id, course, now, now);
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

	private long sessionCount(TestProfile profile) {
		return jdbc.queryForObject("""
				SELECT COUNT(*) FROM profile_recommendation_sessions
				WHERE owner_profile_id = ?
				""", Long.class, UUID.fromString(profile.id()));
	}

	private long impressionCount() {
		return jdbc.queryForObject("""
				SELECT COUNT(*) FROM profile_recommendation_impressions
				WHERE source_profile_id = ?
				""", Long.class, UUID.fromString(viewer.id()));
	}

	private void setTime(LocalDateTime value) {
		ZoneId zone = ZoneId.systemDefault();
		when(clock.getZone()).thenReturn(zone);
		when(clock.instant()).thenReturn(value.atZone(zone).toInstant());
	}
}
