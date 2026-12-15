package ru.itmo.nemat.weezzy.notification;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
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
import ru.itmo.nemat.weezzy.connection.block.ProfileBlockService;
import ru.itmo.nemat.weezzy.location.Location;
import ru.itmo.nemat.weezzy.location.LocationRepository;
import ru.itmo.nemat.weezzy.location.LocationType;
import ru.itmo.nemat.weezzy.location.University;
import ru.itmo.nemat.weezzy.location.UniversityRepository;
import ru.itmo.nemat.weezzy.moderation.sanction.AccountSanction;
import ru.itmo.nemat.weezzy.moderation.sanction.AccountSanctionRepository;
import ru.itmo.nemat.weezzy.moderation.sanction.AccountSanctionType;
import ru.itmo.nemat.weezzy.notification.dto.NotificationResponse;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser.TestProfile;
import ru.itmo.nemat.weezzy.support.TeamPositionTestData;
import ru.itmo.nemat.weezzy.team.TeamService;
import ru.itmo.nemat.weezzy.team.dto.CreateTeamRequest;
import ru.itmo.nemat.weezzy.team.invitation.TeamInvitationService;
import ru.itmo.nemat.weezzy.team.request.TeamRequestService;
import ru.itmo.nemat.weezzy.team.request.dto.CreateRecruitmentRequest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.itmo.nemat.weezzy.support.ProfilePhotoTestData.insertReadyPhoto;

@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(properties = {
		"app.lunch.matching.enabled=false", "app.lunch.lifecycle.enabled=false",
		"spring.jpa.open-in-view=false"
})
class NotificationDetailsTests {
	private static final String ENDPOINT = "/api/notifications/me";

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
	private NotificationService notifications;
	@Autowired
	private TeamService teams;
	@Autowired
	private TeamRequestService requests;
	@Autowired
	private TeamInvitationService invitations;
	@Autowired
	private ProfileBlockService blocks;
	@Autowired
	private AccountSanctionRepository sanctions;
	@Autowired
	private UniversityRepository universities;
	@Autowired
	private LocationRepository locations;
	@Autowired
	private EntityManagerFactory entityManagerFactory;

	private TestProfile viewer;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@BeforeEach
	void setUp() throws Exception {
		viewer = profile("Viewer");
	}

	@Test
	void likeAndMatchShowCurrentProfileWithAvatar() throws Exception {
		TestProfile liker = profile("Anna");
		UUID photoId = insertReadyPhoto(jdbc, profileId(liker));
		TestProfile matched = profile("Boris");
		Notification like = notify(NotificationType.NEW_LIKE,
				Map.of("sourceProfileId", liker.id()));
		Notification match = notify(NotificationType.NEW_MATCH,
				Map.of("matchedProfileId", matched.id()));
		jdbc.update("UPDATE profiles SET display_name = 'Anya' WHERE id = ?", profileId(liker));

		Map<String, JsonNode> page = page();

		JsonNode likeProfile = page.get(like.getId().toString()).path("profile");
		assertThat(likeProfile.path("profileId").asText()).isEqualTo(liker.id());
		assertThat(likeProfile.path("displayName").asText()).isEqualTo("Anya");
		assertThat(likeProfile.path("photo").path("id").asText())
				.isEqualTo(photoId.toString());
		assertThat(likeProfile.path("photo").path("downloadUrl").asText()).isNotBlank();
		assertThat(likeProfile.has("telegram")).isFalse();
		JsonNode matchNode = page.get(match.getId().toString());
		assertThat(matchNode.path("profile").path("displayName").asText()).isEqualTo("Boris");
		assertThat(absent(matchNode.path("profile").path("photo"))).isTrue();
		assertThat(matchNode.path("payload").path("matchedProfileId").asText())
				.isEqualTo(matched.id());
		assertThat(absent(matchNode.path("team"))).isTrue();
		assertThat(absent(matchNode.path("location"))).isTrue();
	}

	@Test
	void unavailableProfilesKeepNotificationWithoutCard() throws Exception {
		TestProfile blockedByViewer = profile("Blocked");
		blocks.block(profileId(viewer), profileId(blockedByViewer));
		TestProfile blockingViewer = profile("Blocking");
		blocks.block(profileId(blockingViewer), profileId(viewer));
		TestProfile banned = profile("Banned");
		restrict(banned);
		TestProfile deleted = profile("Deleted");
		mockMvc.perform(deleted.owner().authorize(delete("/api/users/me"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"currentPassword\":\"password123\"}"))
				.andExpect(status().is2xxSuccessful());
		List<Object> sources = List.of(
				blockedByViewer.id(), blockingViewer.id(), banned.id(), deleted.id(),
				UUID.randomUUID().toString(), "not-a-uuid", 42
		);
		sources.forEach(source -> notify(NotificationType.NEW_LIKE,
				Map.of("sourceProfileId", source)));

		Map<String, JsonNode> page = page();

		assertThat(page).hasSize(sources.size());
		assertThat(page.values()).allSatisfy(node -> {
			assertThat(node.path("type").asText()).isEqualTo("NEW_LIKE");
			assertThat(absent(node.path("profile"))).isTrue();
		});
	}

	@Test
	void teamNotificationsShowTeamPositionAndCounterpart() throws Exception {
		UUID teamId = teams.createForUser(userId(viewer), new CreateTeamRequest(
				"Rocket", "Description", "Build a rocket", "Founder")).id();
		UUID positionId = TeamPositionTestData.createPosition(jdbc, teamId, "Backend", 3);
		TestProfile invitee = profile("Ivan");
		UUID invitationId = invitations.send(userId(viewer), teamId, profileId(invitee),
				positionId).id();
		TestProfile applicant = profile("Vera");
		UUID requestId = requests.createForUser(userId(viewer), teamId,
				new CreateRecruitmentRequest("Recruitment", "Description",
						LocalDateTime.now().plusDays(2), Set.of(positionId))).id();
		UUID linkId = jdbc.queryForObject("""
				SELECT id FROM team_request_positions
				WHERE request_id = ? AND team_position_id = ?
				""", UUID.class, requestId, positionId);
		UUID applicationId = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO team_applications
				(id, position_id, applicant_profile_id, status, created_at)
				VALUES (?, ?, ?, 'PENDING', NOW())
				""", applicationId, linkId, profileId(applicant));

		Notification accepted = notify(NotificationType.TEAM_INVITATION_ACCEPTED, Map.of(
				"invitationId", invitationId.toString(), "teamId", teamId.toString(),
				"positionId", positionId.toString(), "status", "ACCEPTED"));
		Notification received = notify(NotificationType.TEAM_APPLICATION_RECEIVED, Map.of(
				"applicationId", applicationId.toString(), "teamId", teamId.toString(),
				"requestId", requestId.toString(), "positionId", linkId.toString(),
				"teamPositionId", positionId.toString(), "status", "PENDING"));
		Notification decided = notify(NotificationType.TEAM_APPLICATION_DECLINED, Map.of(
				"applicationId", applicationId.toString(), "teamId", teamId.toString(),
				"requestId", requestId.toString(), "positionId", linkId.toString(),
				"teamPositionId", positionId.toString(), "status", "DECLINED"));
		Notification missingPosition = notify(NotificationType.TEAM_INVITATION_CANCELLED,
				Map.of("invitationId", invitationId.toString(),
						"positionId", UUID.randomUUID().toString()));

		Map<String, JsonNode> page = page();

		assertTeam(page.get(accepted.getId().toString()), teamId, positionId);
		assertThat(page.get(accepted.getId().toString()).path("profile")
				.path("displayName").asText()).isEqualTo("Ivan");
		assertTeam(page.get(received.getId().toString()), teamId, positionId);
		assertThat(page.get(received.getId().toString()).path("profile")
				.path("profileId").asText()).isEqualTo(applicant.id());
		assertTeam(page.get(decided.getId().toString()), teamId, positionId);
		assertThat(absent(page.get(decided.getId().toString()).path("profile"))).isTrue();
		JsonNode missing = page.get(missingPosition.getId().toString());
		assertThat(absent(missing.path("team"))).isTrue();
		assertThat(absent(missing.path("profile"))).isTrue();
	}

	@Test
	void lunchNotificationsShowLocation() throws Exception {
		Location location = location("Kronverksky dining room");
		UUID requestId = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO lunch_requests
				(id, profile_id, location_id, status, topic, time_slot)
				VALUES (?, ?, ?, 'EXPIRED', 'CASUAL_CHAT', ?)
				""", requestId, profileId(viewer), location.getId(),
				LocalDateTime.now().plusHours(1));
		Notification formed = notify(NotificationType.LUNCH_GROUP_FORMED, Map.of(
				"groupId", UUID.randomUUID().toString(),
				"locationId", location.getId().toString(),
				"timeSlot", "2026-12-18T13:00:00", "topic", "CASUAL_CHAT"));
		Notification extension = notify(NotificationType.LUNCH_EXTENSION_REQUESTED, Map.of(
				"requestId", requestId.toString(), "topic", "CASUAL_CHAT"));
		Notification sanction = notify(NotificationType.ADMIN_SANCTION, Map.of(
				"sanctionId", UUID.randomUUID().toString(), "type", "PERMANENT_BAN",
				"reason", "Spam"));

		Map<String, JsonNode> page = page();

		for (Notification notification : List.of(formed, extension)) {
			JsonNode node = page.get(notification.getId().toString());
			assertThat(node.path("location").path("locationId").asText())
					.isEqualTo(location.getId().toString());
			assertThat(node.path("location").path("name").asText())
					.isEqualTo("Kronverksky dining room");
			assertThat(absent(node.path("profile"))).isTrue();
		}
		JsonNode sanctionNode = page.get(sanction.getId().toString());
		assertThat(sanctionNode.path("payload").path("reason").asText()).isEqualTo("Spam");
		assertThat(absent(sanctionNode.path("profile"))).isTrue();
		assertThat(absent(sanctionNode.path("team"))).isTrue();
		assertThat(absent(sanctionNode.path("location"))).isTrue();
	}

	@Test
	void markAsReadReturnsCard() throws Exception {
		TestProfile liker = profile("Anna");
		Notification like = notify(NotificationType.NEW_LIKE,
				Map.of("sourceProfileId", liker.id()));

		mockMvc.perform(viewer.owner().authorize(
						patch(ENDPOINT + "/" + like.getId() + "/read")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.readAt").isNotEmpty())
				.andExpect(jsonPath("$.profile.profileId").value(liker.id()))
				.andExpect(jsonPath("$.profile.displayName").value("Anna"));
	}

	@Test
	void queryCountDoesNotGrowWithNotificationsOnPage() throws Exception {
		UUID teamId = teams.createForUser(userId(viewer), new CreateTeamRequest(
				"Rocket", "Description", "Build a rocket", "Founder")).id();
		Location location = location("Dining room");
		for (int index = 0; index < 4; index++) {
			allKinds(teamId, location);
		}
		allKinds(teamId, location);
		UUID userId = userId(viewer);

		var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		try {
			statistics.clear();
			List<NotificationResponse> small = notifications.findPage(userId, null, 6).content();
			long single = statistics.getPrepareStatementCount();
			statistics.clear();
			List<NotificationResponse> full = notifications.findPage(userId, null, 100).content();
			long all = statistics.getPrepareStatementCount();

			assertThat(small).hasSize(6);
			assertThat(full).hasSize(30);
			assertThat(full).filteredOn(item -> item.profile() != null).hasSize(10);
			assertThat(full).filteredOn(item -> item.profile() != null)
					.allSatisfy(item -> assertThat(item.profile().photo()).isNotNull());
			assertThat(full).filteredOn(item -> item.team() != null).hasSize(10);
			assertThat(full).filteredOn(item -> item.location() != null).hasSize(10);
			assertThat(all).isEqualTo(single);
			assertThat(single).isLessThanOrEqualTo(12);
		} finally {
			statistics.setStatisticsEnabled(false);
		}
	}

	private void allKinds(UUID teamId, Location location) throws Exception {
		UUID positionId = TeamPositionTestData.createPosition(jdbc, teamId, "Backend", 10);
		UUID requestId = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO lunch_requests
				(id, profile_id, location_id, status, topic, time_slot)
				VALUES (?, ?, ?, 'EXPIRED', 'CASUAL_CHAT', ?)
				""", requestId, profileId(viewer), location.getId(), LocalDateTime.now());
		TestProfile invitee = profile("Invitee");
		insertReadyPhoto(jdbc, profileId(invitee));
		UUID invitationId = invitations.send(userId(viewer), teamId, profileId(invitee),
				positionId).id();
		TestProfile liker = profile("Liker");
		insertReadyPhoto(jdbc, profileId(liker));

		notify(NotificationType.LUNCH_EXTENSION_REQUESTED,
				Map.of("requestId", requestId.toString()));
		notify(NotificationType.LUNCH_GROUP_FORMED,
				Map.of("locationId", location.getId().toString()));
		notify(NotificationType.TEAM_INVITATION_RECEIVED,
				Map.of("positionId", positionId.toString()));
		notify(NotificationType.ADMIN_SANCTION, Map.of("type", "PERMANENT_BAN"));
		notify(NotificationType.TEAM_INVITATION_ACCEPTED, Map.of(
				"invitationId", invitationId.toString(), "positionId", positionId.toString()));
		notify(NotificationType.NEW_LIKE, Map.of("sourceProfileId", liker.id()));
	}

	private void assertTeam(JsonNode node, UUID teamId, UUID positionId) {
		JsonNode team = node.path("team");
		assertThat(team.path("teamId").asText()).isEqualTo(teamId.toString());
		assertThat(team.path("name").asText()).isEqualTo("Rocket");
		assertThat(team.path("positionId").asText()).isEqualTo(positionId.toString());
		assertThat(team.path("positionName").asText()).isEqualTo("Backend");
	}

	private static boolean absent(JsonNode node) {
		return node.isNull() || node.isMissingNode();
	}

	private Map<String, JsonNode> page() throws Exception {
		String body = mockMvc.perform(viewer.owner().authorize(get(ENDPOINT))
						.param("limit", "100"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
		Map<String, JsonNode> result = new HashMap<>();
		for (JsonNode node : objectMapper.readTree(body).path("content")) {
			result.put(node.path("id").asText(), node);
		}
		return result;
	}

	private Notification notify(NotificationType type, Map<String, Object> payload) {
		return notifications.createIfAbsent(userId(viewer), type, payload, UUID.randomUUID());
	}

	private Location location(String name) {
		University university = new University();
		university.setName("University " + UUID.randomUUID());
		university.setCity("Saint Petersburg");
		university = universities.saveAndFlush(university);
		Location location = new Location();
		location.setUniversity(university);
		location.setType(LocationType.DINING_ROOM);
		location.setName(name);
		location.setAddress("Kronverksky Prospekt 49");
		return locations.saveAndFlush(location);
	}

	private void restrict(TestProfile profile) {
		AccountSanction sanction = new AccountSanction();
		sanction.setTargetUserId(userId(profile));
		sanction.setTargetProfileId(profileId(profile));
		sanction.setType(AccountSanctionType.PERMANENT_BAN);
		sanction.setReason("Test");
		sanction.setCreatedByUserId(userId(viewer));
		sanctions.saveAndFlush(sanction);
	}

	private TestProfile profile(String displayName) throws Exception {
		TestProfile result = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile(displayName);
		jdbc.update("UPDATE profiles SET status = 'ACTIVE' WHERE id = ?", profileId(result));
		return result;
	}

	private static UUID userId(TestProfile profile) {
		return UUID.fromString(profile.owner().userId());
	}

	private static UUID profileId(TestProfile profile) {
		return UUID.fromString(profile.id());
	}
}
