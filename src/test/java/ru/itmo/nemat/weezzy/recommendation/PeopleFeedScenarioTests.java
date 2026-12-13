package ru.itmo.nemat.weezzy.recommendation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import ru.itmo.nemat.weezzy.outbox.worker.OutboxEventClaimService;
import ru.itmo.nemat.weezzy.outbox.worker.OutboxEventProcessor;
import ru.itmo.nemat.weezzy.recommendation.page.ProfileRecommendationPageService;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionService;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser.TestProfile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(properties = {
		"app.lunch.matching.enabled=false", "app.lunch.lifecycle.enabled=false",
		"spring.jpa.open-in-view=false",
		"app.recommendation.session.max-active-per-profile=3",
		"app.recommendation.session.max-entries=8"
})
class PeopleFeedScenarioTests {
	private static final String BASE = "/api/recommendations/me/sessions";
	private static final String WORKER_ID = "people-feed-scenario";
	private static final String PASSWORD_BODY = "{\"currentPassword\":\"password123\"}";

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
	private ProfileRecommendationSessionService sessionService;
	@Autowired
	private OutboxEventClaimService outboxClaims;
	@Autowired
	private OutboxEventProcessor outboxProcessor;
	@MockitoSpyBean
	private ProfileRecommendationPageService pages;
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
		skill = UUID.randomUUID();
		jdbc.update("INSERT INTO skills (id, name, created_at) VALUES (?, ?, ?)",
				skill, skill.toString(), now);
		viewer = person("Viewer");
	}

	@Test
	void votesSurviveGoingBackCanBeRemovedAndAffectOnlyNextSessions() throws Exception {
		candidates(5);
		var first = create(viewer, 2);
		String session = first.path("sessionId").asText();
		String liked = target(first, 0);
		String passed = target(first, 1);
		show(viewer, first, 0);
		vote(viewer, liked, "LIKE");
		vote(viewer, passed, "PASS");

		var second = read(viewer, session, first.path("nextCursor").asText());
		var back = read(viewer, session, second.path("previousCursor").asText());
		assertThat(targets(back)).containsExactly(liked, passed);
		assertThat(votes(back)).containsExactly("LIKE", "PASS");
		assertThat(targets(create(viewer, 20)))
				.hasSize(3).doesNotContain(liked, passed);

		removeVote(viewer, liked);
		removeVote(viewer, passed);
		assertThat(read(viewer, session, back.path("pageCursor").asText())).isEqualTo(first);

		assertThat(targets(create(viewer, 20)))
				.hasSize(4).contains(passed).doesNotContain(liked);
		setTime(now.plusDays(7).plusSeconds(1));
		assertThat(targets(create(viewer, 20))).hasSize(5).contains(liked, passed);
	}

	@Test
	void changedMindReplacesVoteOnReturnedCard() throws Exception {
		candidates(2);
		var first = create(viewer, 1);
		String session = first.path("sessionId").asText();
		String person = target(first, 0);

		vote(viewer, person, "PASS");
		var second = read(viewer, session, first.path("nextCursor").asText());
		vote(viewer, person, "LIKE");

		assertThat(votes(read(viewer, session, second.path("previousCursor").asText())))
				.containsExactly("LIKE");
	}

	@Test
	void matchAppearsInBothFeedsAndDisappearsAfterVoteRemoval() throws Exception {
		TestProfile other = person("Other");
		var mine = create(viewer, 20);
		var theirs = create(other, 20);
		String mySession = mine.path("sessionId").asText();
		String theirSession = theirs.path("sessionId").asText();
		assertThat(targets(mine)).containsExactly(other.id());
		assertThat(targets(theirs)).containsExactly(viewer.id());

		vote(other, viewer.id(), "LIKE");
		assertCard(read(viewer, mySession, null), null, false);
		assertThat(vote(viewer, other.id(), "LIKE").path("matched").asBoolean()).isTrue();
		assertCard(read(viewer, mySession, null), "LIKE", true);
		assertCard(read(other, theirSession, null), "LIKE", true);
		assertThat(read(viewer, mySession, null).toString()).doesNotContain("\"telegram\"");
		deliverNotifications();
		assertThat(inbox(viewer)).containsExactlyInAnyOrder("NEW_LIKE", "NEW_MATCH");
		assertThat(inbox(other)).containsExactly("NEW_MATCH");
		assertThat(matches(viewer)).containsExactly(other.id());

		removeVote(viewer, other.id());
		assertCard(read(viewer, mySession, null), null, false);
		assertCard(read(other, theirSession, null), "LIKE", false);
		assertThat(matches(viewer)).isEmpty();
		assertThat(matches(other)).isEmpty();

		assertThat(vote(viewer, other.id(), "LIKE").path("matched").asBoolean()).isTrue();
		deliverNotifications();
		assertCard(read(viewer, mySession, null), "LIKE", true);
		assertThat(inbox(viewer)).containsExactlyInAnyOrder("NEW_LIKE", "NEW_MATCH");
		assertThat(inbox(other)).containsExactly("NEW_MATCH");
	}

	@Test
	void unmatchingFromMatchListIsReflectedInOpenSession() throws Exception {
		TestProfile other = person("Other");
		String mySession = create(viewer, 20).path("sessionId").asText();
		String theirSession = create(other, 20).path("sessionId").asText();
		vote(other, viewer.id(), "LIKE");
		vote(viewer, other.id(), "LIKE");

		send(viewer, HttpMethod.DELETE, "/api/matches/" + other.id(), null)
				.andExpect(status().isNoContent());

		assertCard(read(viewer, mySession, null), "PASS", false);
		assertCard(read(other, theirSession, null), "LIKE", false);
		removeVote(viewer, other.id());
		assertCard(read(viewer, mySession, null), null, false);
	}

	@ParameterizedTest
	@ValueSource(strings = {"blocked", "blocker", "hidden", "sanctioned", "deleted"})
	void unavailablePersonLeavesEmptyWindowWithoutShiftingOthers(String reason)
			throws Exception {
		Map<String, TestProfile> people = new HashMap<>();
		for (int index = 0; index < 3; index++) {
			TestProfile person = person("Person");
			people.put(person.id(), person);
		}
		var first = create(viewer, 1);
		String session = first.path("sessionId").asText();
		var second = read(viewer, session, first.path("nextCursor").asText());
		var third = read(viewer, session, second.path("nextCursor").asText());
		TestProfile person = people.get(target(second, 0));
		vote(viewer, person.id(), "LIKE");

		switch (reason) {
			case "blocked" -> send(viewer, HttpMethod.POST, "/api/blocks/" + person.id(), null)
					.andExpect(status().isOk());
			case "blocker" -> send(person, HttpMethod.POST, "/api/blocks/" + viewer.id(), null)
					.andExpect(status().isOk());
			case "hidden" -> setStatus(person, "HIDDEN");
			case "sanctioned" -> ban(person);
			case "deleted" -> send(person, HttpMethod.DELETE, "/api/users/me", PASSWORD_BODY)
					.andExpect(status().isNoContent());
			default -> throw new IllegalArgumentException(reason);
		}

		var middle = read(viewer, session, first.path("nextCursor").asText());
		assertThat(middle.path("items")).isEmpty();
		assertThat(read(viewer, session, middle.path("nextCursor").asText())).isEqualTo(third);
		assertThat(read(viewer, session, middle.path("previousCursor").asText()))
				.isEqualTo(first);
		send(viewer, HttpMethod.POST, BASE + "/" + session + "/impressions",
				impressionBody(second, 0)).andExpect(status().isNoContent());
		assertThat(impressions()).isEmpty();
		removeVote(viewer, person.id());

		switch (reason) {
			case "blocked" -> send(viewer, HttpMethod.DELETE, "/api/blocks/" + person.id(), null)
					.andExpect(status().isNoContent());
			case "blocker" -> send(person, HttpMethod.DELETE, "/api/blocks/" + viewer.id(), null)
					.andExpect(status().isNoContent());
			case "hidden" -> setStatus(person, "ACTIVE");
			case "sanctioned" -> unban(person);
			default -> {
				assertThat(targets(create(viewer, 20)))
						.hasSize(2).doesNotContain(person.id());
				return;
			}
		}
		assertThat(read(viewer, session, middle.path("pageCursor").asText()))
				.isEqualTo(second);
	}

	@Test
	void longJourneyBackKeepsSameWindowsAfterImpressionsAndLostCache() throws Exception {
		candidates(7);
		UUID key = UUID.randomUUID();
		List<JsonNode> forward = new ArrayList<>();
		forward.add(json(create(viewer, key, 2).andExpect(status().isCreated())));
		String session = forward.getFirst().path("sessionId").asText();
		while (!forward.getLast().path("nextCursor").isNull()) {
			forward.add(read(viewer, session, forward.getLast().path("nextCursor").asText()));
		}
		assertThat(forward).hasSize(4);
		assertThat(forward.stream().flatMap(page -> targets(page).stream()))
				.hasSize(7).doesNotHaveDuplicates();
		for (JsonNode page : forward) {
			show(viewer, page, 0);
		}

		JsonNode current = forward.getLast();
		for (int index = forward.size() - 2; index >= 0; index--) {
			current = read(viewer, session, current.path("previousCursor").asText());
			assertThat(current).isEqualTo(forward.get(index));
		}
		assertThat(current.path("previousCursor").isNull()).isTrue();
		assertThat(read(viewer, session, forward.get(2).path("pageCursor").asText()))
				.isEqualTo(forward.get(2));
		assertThat(json(create(viewer, key, 2).andExpect(status().isOk())))
				.isEqualTo(forward.getFirst());
	}

	@Test
	void refreshingLimitedFeedContinuesWithRemainingPeople() throws Exception {
		candidates(10);
		var limited = create(viewer, 20);
		assertThat(limited.path("snapshotLimited").asBoolean()).isTrue();
		assertThat(limited.path("entryCount").asInt()).isEqualTo(8);
		for (int index = 0; index < 8; index++) {
			show(viewer, limited, index);
		}

		var refreshed = create(viewer, 20);

		assertThat(refreshed.path("snapshotLimited").asBoolean()).isFalse();
		assertThat(targets(refreshed)).hasSize(2)
				.doesNotContainAnyElementsOf(targets(limited));
	}

	@Test
	void expiredSessionIsReplacedOnlyByExplicitNewOne() throws Exception {
		candidates(3);
		UUID key = UUID.randomUUID();
		var first = json(create(viewer, key, 1).andExpect(status().isCreated()));
		String session = first.path("sessionId").asText();
		show(viewer, first, 0);
		var second = read(viewer, session, first.path("nextCursor").asText());
		setTime(now.plusDays(1));

		find(viewer, session, second.path("nextCursor").asText())
				.andExpect(status().isNotFound());
		send(viewer, HttpMethod.POST, BASE + "/" + session + "/impressions",
				impressionBody(second, 0)).andExpect(status().isNotFound());
		create(viewer, key, 1).andExpect(status().isNotFound());

		assertThat(targets(create(viewer, 20)))
				.hasSize(2).contains(target(second, 0)).doesNotContain(target(first, 0));
	}

	@Test
	void sessionEvictedBeforeFirstPageReturnsNotFoundAndKeyCanBeReused() throws Exception {
		candidates(1);
		UUID profileId = UUID.fromString(viewer.id());
		doAnswer(invocation -> {
			try (var executor = Executors.newSingleThreadExecutor()) {
				for (int index = 1; index <= 3; index++) {
					setTime(now.plusMinutes(index));
					executor.submit(() -> sessionService.createForProfile(
									profileId, UUID.randomUUID(), 20, null))
							.get(10, TimeUnit.SECONDS);
				}
			}
			return invocation.callRealMethod();
		}).doCallRealMethod().when(AopTestUtils
						.<ProfileRecommendationPageService>getUltimateTargetObject(pages))
				.findForProfile(any(), any(), any());
		UUID key = UUID.randomUUID();

		create(viewer, key, 20).andExpect(status().isNotFound());
		setTime(now.plusMinutes(4));
		var page = json(create(viewer, key, 20).andExpect(status().isCreated()));

		assertThat(targets(page)).hasSize(1);
	}

	@Test
	void sanctionedViewerReturnsToSameSessionAfterRevocation() throws Exception {
		candidates(2);
		var first = create(viewer, 1);
		String session = first.path("sessionId").asText();
		ban(viewer);
		find(viewer, session, first.path("nextCursor").asText())
				.andExpect(status().isForbidden());

		unban(viewer);

		var second = read(viewer, session, first.path("nextCursor").asText());
		assertThat(read(viewer, session, second.path("previousCursor").asText()))
				.isEqualTo(first);
	}

	@Test
	void deletingViewerAccountRemovesFeedButKeepsOtherSessions() throws Exception {
		TestProfile other = person("Other");
		var mine = create(viewer, 20);
		String mySession = mine.path("sessionId").asText();
		String theirSession = create(other, 20).path("sessionId").asText();
		show(viewer, mine, 0);

		send(viewer, HttpMethod.DELETE, "/api/users/me", PASSWORD_BODY)
				.andExpect(status().isNoContent());

		find(viewer, mySession, null).andExpect(status().isUnauthorized());
		assertThat(jdbc.queryForObject("""
				SELECT (SELECT COUNT(*) FROM profile_recommendation_sessions
				        WHERE owner_profile_id = ?)
				     + (SELECT COUNT(*) FROM profile_recommendation_entries
				        WHERE session_id = ?)
				""", Long.class, UUID.fromString(viewer.id()), UUID.fromString(mySession)))
				.isZero();
		assertThat(impressions()).isEmpty();
		var theirs = read(other, theirSession, null);
		assertThat(theirs.path("entryCount").asInt()).isEqualTo(1);
		assertThat(theirs.path("items")).isEmpty();
	}

	@Test
	void oldAndNewFeedsShareImpressionHistory() throws Exception {
		candidates(3);
		JsonNode legacy = json(mockMvc.perform(viewer.owner().authorize(
				get("/api/recommendations")).param("limit", "1")).andExpect(status().isOk()));
		String shownByOldFeed = legacy.path("content").get(0)
				.path("profile").path("id").asText();

		var page = create(viewer, 20);
		assertThat(targets(page)).hasSize(2).doesNotContain(shownByOldFeed);
		show(viewer, page, 0);

		JsonNode rest = json(mockMvc.perform(viewer.owner().authorize(
				get("/api/recommendations"))).andExpect(status().isOk()));
		assertThat(rest.path("content")).hasSize(1);
		assertThat(rest.path("content").get(0).path("profile").path("id").asText())
				.isEqualTo(target(page, 1));
	}

	private JsonNode create(TestProfile profile, int pageSize) throws Exception {
		return json(create(profile, UUID.randomUUID(), pageSize)
				.andExpect(status().isCreated()));
	}

	private ResultActions create(TestProfile profile, UUID key, int pageSize)
			throws Exception {
		return send(profile, HttpMethod.POST, BASE,
				"{\"clientRequestId\":\"%s\",\"pageSize\":%d}".formatted(key, pageSize));
	}

	private JsonNode read(TestProfile profile, String session, String cursor)
			throws Exception {
		return json(find(profile, session, cursor).andExpect(status().isOk()));
	}

	private ResultActions find(TestProfile profile, String session, String cursor)
			throws Exception {
		var request = get(BASE + "/" + session);
		if (cursor != null) {
			request.param("cursor", cursor);
		}
		return mockMvc.perform(profile.owner().authorize(request));
	}

	private void show(TestProfile profile, JsonNode page, int index) throws Exception {
		send(profile, HttpMethod.POST,
				BASE + "/" + page.path("sessionId").asText() + "/impressions",
				impressionBody(page, index)).andExpect(status().isNoContent());
	}

	private String impressionBody(JsonNode page, int index) {
		return "{\"entryIds\":[\"%s\"]}".formatted(
				page.path("items").get(index).path("entryId").asText());
	}

	private JsonNode vote(TestProfile source, String target, String action)
			throws Exception {
		return json(send(source, HttpMethod.POST, "/api/votes/" + target,
				"{\"action\":\"" + action + "\"}").andExpect(status().isOk()));
	}

	private void removeVote(TestProfile source, String target) throws Exception {
		send(source, HttpMethod.DELETE, "/api/votes/" + target, null)
				.andExpect(status().isNoContent());
	}

	private ResultActions send(
			TestProfile profile,
			HttpMethod method,
			String path,
			String body
	) throws Exception {
		var request = request(method, path);
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mockMvc.perform(profile.owner().authorize(request));
	}

	private JsonNode json(ResultActions result) throws Exception {
		return objectMapper.readTree(
				result.andReturn().getResponse().getContentAsString());
	}

	private void assertCard(JsonNode page, String vote, boolean matched) {
		assertThat(page.path("items")).hasSize(1);
		assertThat(votes(page)).containsExactly(vote);
		assertThat(page.path("items").get(0).path("matched").asBoolean()).isEqualTo(matched);
	}

	private String target(JsonNode page, int index) {
		return targets(page).get(index);
	}

	private List<String> targets(JsonNode page) {
		List<String> ids = new ArrayList<>();
		page.path("items").forEach(item ->
				ids.add(item.path("profile").path("id").asText()));
		return ids;
	}

	private List<String> votes(JsonNode page) {
		List<String> votes = new ArrayList<>();
		page.path("items").forEach(item -> votes.add(
				item.path("myVote").isNull() ? null : item.path("myVote").asText()));
		return votes;
	}

	private List<String> matches(TestProfile profile) throws Exception {
		List<String> ids = new ArrayList<>();
		json(mockMvc.perform(profile.owner().authorize(get("/api/matches")))
				.andExpect(status().isOk())).path("content").forEach(match ->
				ids.add(match.path("matchedProfile").path("id").asText()));
		return ids;
	}

	private List<String> inbox(TestProfile profile) throws Exception {
		List<String> types = new ArrayList<>();
		json(mockMvc.perform(profile.owner().authorize(get("/api/notifications/me")))
				.andExpect(status().isOk())).path("content").forEach(notification ->
				types.add(notification.path("type").asText()));
		return types;
	}

	private void deliverNotifications() {
		LocalDateTime processingTime = LocalDateTime.now().plusMinutes(1);
		outboxClaims.claimBatch(WORKER_ID, 100, processingTime).forEach(eventId ->
				outboxProcessor.process(eventId, WORKER_ID, processingTime));
	}

	private List<UUID> impressions() {
		return jdbc.queryForList("""
				SELECT target_profile_id FROM profile_recommendation_impressions
				WHERE source_profile_id = ?
				""", UUID.class, UUID.fromString(viewer.id()));
	}

	private TestProfile person(String name) throws Exception {
		TestProfile profile = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile(name);
		setStatus(profile, "ACTIVE");
		linkSkill(UUID.fromString(profile.id()));
		return profile;
	}

	private void candidates(int count) {
		for (int index = 0; index < count; index++) {
			UUID id = UUID.randomUUID();
			jdbc.update("""
					INSERT INTO profiles (id, display_name, status, created_at, updated_at)
					VALUES (?, 'Person', 'ACTIVE', ?, ?)
					""", id, now, now);
			linkSkill(id);
		}
	}

	private void linkSkill(UUID profileId) {
		jdbc.update("""
				INSERT INTO profile_skills (profile_id, skill_id, created_at)
				VALUES (?, ?, ?)
				""", profileId, skill, now);
	}

	private void setStatus(TestProfile profile, String status) {
		jdbc.update("UPDATE profiles SET status = ? WHERE id = ?",
				status, UUID.fromString(profile.id()));
	}

	private void ban(TestProfile profile) {
		UUID userId = UUID.fromString(profile.owner().userId());
		jdbc.update("""
				INSERT INTO account_sanctions
				(id, target_user_id, type, status, reason, created_by_user_id,
				 created_at, updated_at)
				VALUES (?, ?, 'PERMANENT_BAN', 'ACTIVE', 'Test', ?, ?, ?)
				""", UUID.randomUUID(), userId, userId, now, now);
	}

	private void unban(TestProfile profile) {
		jdbc.update("DELETE FROM account_sanctions WHERE target_user_id = ?",
				UUID.fromString(profile.owner().userId()));
	}

	private void setTime(LocalDateTime value) {
		ZoneId zone = ZoneId.systemDefault();
		when(clock.getZone()).thenReturn(zone);
		when(clock.instant()).thenReturn(value.atZone(zone).toInstant());
	}
}
