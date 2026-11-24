package ru.itmo.nemat.weezzy.team;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import ru.itmo.nemat.weezzy.common.dto.PageResponse;
import ru.itmo.nemat.weezzy.moderation.sanction.AccountSanction;
import ru.itmo.nemat.weezzy.moderation.sanction.AccountSanctionRepository;
import ru.itmo.nemat.weezzy.moderation.sanction.AccountSanctionType;
import ru.itmo.nemat.weezzy.profile.ProfileStatus;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser;
import ru.itmo.nemat.weezzy.support.AuthenticatedTestUser.TestProfile;
import ru.itmo.nemat.weezzy.team.dto.CreateTeamRequest;
import ru.itmo.nemat.weezzy.team.dto.TeamMembershipResponse;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.itmo.nemat.weezzy.support.TeamPositionTestData.createPosition;

@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(properties = {
		"app.lunch.matching.enabled=false",
		"app.lunch.lifecycle.enabled=false",
		"spring.jpa.open-in-view=false"
})
class TeamMembershipListTests {
	private static final DockerImageName POSTGRES_IMAGE =
			DockerImageName.parse("pgvector/pgvector:pg17")
					.asCompatibleSubstituteFor("postgres");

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

	@Autowired
	private TeamService service;

	@Autowired
	private AccountSanctionRepository sanctionRepository;

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@DynamicPropertySource
	static void postgresProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@Test
	void listsOwnedAndJoinedTeamsWithPositionAndSlotsWithoutContacts() throws Exception {
		TestProfile user = activeProfile("User");
		TestProfile otherOwner = activeProfile("Other owner");
		UUID ownedTeam = createTeam(user, "Owned", "Lead");
		UUID joinedTeam = createTeam(otherOwner, "Joined", "Founder");
		UUID designer = createPosition(jdbcTemplate, joinedTeam, "Designer", 3);
		addMember(joinedTeam, user, designer, LocalDateTime.now().plusMinutes(1));

		mockMvc.perform(user.owner().authorize(get("/api/teams/me")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.content[0].teamId").value(joinedTeam.toString()))
				.andExpect(jsonPath("$.content[0].name").value("Joined"))
				.andExpect(jsonPath("$.content[0].purpose").value("Build project"))
				.andExpect(jsonPath("$.content[0].status").value("ACTIVE"))
				.andExpect(jsonPath("$.content[0].ownerProfileId").value(otherOwner.id()))
				.andExpect(jsonPath("$.content[0].owner").value(false))
				.andExpect(jsonPath("$.content[0].positionId").value(designer.toString()))
				.andExpect(jsonPath("$.content[0].positionName").value("Designer"))
				.andExpect(jsonPath("$.content[0].memberCount").value(2))
				.andExpect(jsonPath("$.content[0].remainingSlotsCount").value(2))
				.andExpect(jsonPath("$.content[0].joinedAt").isNotEmpty())
				.andExpect(jsonPath("$.content[0].updatedAt").isNotEmpty())
				.andExpect(jsonPath("$.content[0].members").doesNotExist())
				.andExpect(jsonPath("$.content[0].telegram").doesNotExist())
				.andExpect(jsonPath("$.content[0].email").doesNotExist())
				.andExpect(jsonPath("$.content[1].teamId").value(ownedTeam.toString()))
				.andExpect(jsonPath("$.content[1].owner").value(true))
				.andExpect(jsonPath("$.content[1].positionName").value("Lead"))
				.andExpect(jsonPath("$.content[1].memberCount").value(1))
				.andExpect(jsonPath("$.content[1].remainingSlotsCount").value(0));
	}

	@Test
	void filtersByTeamStatus() throws Exception {
		TestProfile user = activeProfile("User");
		UUID active = createTeam(user, "Active", "Lead");
		UUID archived = createTeam(user, "Archived", "Lead");
		mockMvc.perform(user.owner().authorize(post("/api/teams/" + archived + "/archive")))
				.andExpect(status().isNoContent());

		mockMvc.perform(user.owner().authorize(get("/api/teams/me").param("status", "ACTIVE")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].teamId").value(active.toString()));
		mockMvc.perform(user.owner().authorize(get("/api/teams/me").param("status", "ARCHIVED")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].teamId").value(archived.toString()))
				.andExpect(jsonPath("$.content[0].status").value("ARCHIVED"));
		mockMvc.perform(user.owner().authorize(get("/api/teams/me")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(2));
	}

	@Test
	void leftRemovedAndInvitedTeamsAreNotListed() throws Exception {
		TestProfile user = activeProfile("User");
		TestProfile owner = activeProfile("Owner");
		UUID left = createTeam(owner, "Left", "Founder");
		UUID removed = createTeam(owner, "Removed", "Founder");
		UUID invited = createTeam(owner, "Invited", "Founder");
		addMember(left, user, createPosition(jdbcTemplate, left, "Dev", 2), LocalDateTime.now());
		addMember(removed, user, createPosition(jdbcTemplate, removed, "Dev", 2),
				LocalDateTime.now());
		UUID invitedPosition = createPosition(jdbcTemplate, invited, "Dev", 2);
		mockMvc.perform(owner.owner().authorize(post("/api/teams/" + invited + "/invitations"))
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"inviteeProfileId", user.id(),
								"positionId", invitedPosition.toString()
						))))
				.andExpect(status().isCreated());

		mockMvc.perform(user.owner().authorize(delete("/api/teams/" + left + "/members/me")))
				.andExpect(status().isNoContent());
		mockMvc.perform(owner.owner().authorize(
						delete("/api/teams/" + removed + "/members/" + user.id())))
				.andExpect(status().isNoContent());

		mockMvc.perform(user.owner().authorize(get("/api/teams/me")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0))
				.andExpect(jsonPath("$.content.length()").value(0));
	}

	@Test
	void otherUsersTeamsAreIsolated() throws Exception {
		TestProfile user = activeProfile("User");
		TestProfile stranger = activeProfile("Stranger");
		UUID own = createTeam(user, "Own", "Lead");
		createTeam(stranger, "Foreign", "Lead");

		mockMvc.perform(user.owner().authorize(get("/api/teams/me")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].teamId").value(own.toString()));
	}

	@ParameterizedTest
	@EnumSource(value = ProfileStatus.class, names = {"DRAFT", "HIDDEN"})
	void membershipStaysListedWhenOwnProfileOrOwnerIsInactive(ProfileStatus status)
			throws Exception {
		TestProfile user = activeProfile("User");
		TestProfile owner = activeProfile("Owner");
		UUID own = createTeam(user, "Own", "Lead");
		UUID joined = createTeam(owner, "Joined", "Founder");
		addMember(joined, user, createPosition(jdbcTemplate, joined, "Dev", 2),
				LocalDateTime.now());
		setProfileStatus(user, status);
		setProfileStatus(owner, status);

		mockMvc.perform(user.owner().authorize(get("/api/teams/me")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.content[*].teamId").value(
						containsInAnyOrder(own.toString(), joined.toString())
				));
	}

	@Test
	void paginatesByJoinTimeDescending() throws Exception {
		TestProfile user = activeProfile("User");
		TestProfile owner = activeProfile("Owner");
		List<UUID> teams = new ArrayList<>();
		LocalDateTime base = LocalDateTime.now().minusHours(1);
		for (int i = 0; i < 3; i++) {
			UUID team = createTeam(owner, "Team " + i, "Founder");
			addMember(team, user, createPosition(jdbcTemplate, team, "Dev", 2),
					base.plusMinutes(i));
			teams.add(team);
		}

		mockMvc.perform(user.owner().authorize(get("/api/teams/me")
						.param("page", "0").param("size", "2")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.totalPages").value(2))
				.andExpect(jsonPath("$.hasNext").value(true))
				.andExpect(jsonPath("$.content[0].teamId").value(teams.get(2).toString()))
				.andExpect(jsonPath("$.content[1].teamId").value(teams.get(1).toString()));
		mockMvc.perform(user.owner().authorize(get("/api/teams/me")
						.param("page", "1").param("size", "2")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.hasNext").value(false))
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].teamId").value(teams.get(0).toString()));
	}

	@ParameterizedTest
	@ValueSource(strings = {"page=-1", "size=0", "size=101", "status=UNKNOWN"})
	void rejectsInvalidParameters(String parameter) throws Exception {
		TestProfile user = activeProfile("User");
		String[] pair = parameter.split("=");

		mockMvc.perform(user.owner().authorize(get("/api/teams/me").param(pair[0], pair[1])))
				.andExpect(status().isBadRequest());
	}

	@Test
	void requiresAuthentication() throws Exception {
		mockMvc.perform(get("/api/teams/me")).andExpect(status().isUnauthorized());
	}

	@Test
	void userWithoutProfileGetsNotFound() throws Exception {
		AuthenticatedTestUser user = AuthenticatedTestUser.register(mockMvc, objectMapper);

		mockMvc.perform(user.authorize(get("/api/teams/me")))
				.andExpect(status().isNotFound());
	}

	@Test
	void sanctionedUserCannotListTeams() throws Exception {
		TestProfile user = activeProfile("User");
		createTeam(user, "Own", "Lead");
		sanction(user);

		mockMvc.perform(user.owner().authorize(get("/api/teams/me")))
				.andExpect(status().isForbidden());
	}

	@Test
	void queryCountDoesNotGrowWithNumberOfTeams() throws Exception {
		TestProfile owner = activeProfile("Owner");
		TestProfile single = activeProfile("Single");
		TestProfile many = activeProfile("Many");
		for (int i = 0; i < 20; i++) {
			UUID team = createTeam(owner, "Team " + i, "Founder");
			UUID position = createPosition(jdbcTemplate, team, "Dev", 5);
			if (i == 0) {
				addMember(team, single, position, LocalDateTime.now());
			}
			addMember(team, many, position, LocalDateTime.now());
		}
		PageRequest pageable = PageRequest.of(0, 50, Sort.by(
				Sort.Order.desc("joinedAt"), Sort.Order.asc("id.teamId")
		));
		var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		try {
			statistics.clear();
			PageResponse<TeamMembershipResponse> one = service.findOwnForUser(
					UUID.fromString(single.owner().userId()), null, pageable
			);
			long count = statistics.getPrepareStatementCount();
			statistics.clear();
			PageResponse<TeamMembershipResponse> twenty = service.findOwnForUser(
					UUID.fromString(many.owner().userId()), null, pageable
			);

			assertThat(one.content()).hasSize(1);
			assertThat(twenty.content()).hasSize(20);
			assertThat(twenty.content()).allSatisfy(item -> {
				assertThat(item.memberCount()).isEqualTo(item.teamId()
						.equals(one.content().getFirst().teamId()) ? 3 : 2);
				assertThat(item.positionName()).isEqualTo("Dev");
			});
			assertThat(statistics.getPrepareStatementCount()).isEqualTo(count);
			assertThat(count).isLessThanOrEqualTo(8);
		} finally {
			statistics.setStatisticsEnabled(false);
		}
	}

	private TestProfile activeProfile(String name) throws Exception {
		TestProfile profile = AuthenticatedTestUser.register(mockMvc, objectMapper)
				.createProfile(name);
		setProfileStatus(profile, ProfileStatus.ACTIVE);
		return profile;
	}

	private void setProfileStatus(TestProfile profile, ProfileStatus status) {
		jdbcTemplate.update("UPDATE profiles SET status = ? WHERE id = ?",
				status.name(), UUID.fromString(profile.id()));
	}

	private UUID createTeam(TestProfile owner, String name, String positionName)
			throws Exception {
		String response = mockMvc.perform(owner.owner().authorize(post("/api/teams"))
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(new CreateTeamRequest(
								name, null, "Build project", positionName
						))))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return UUID.fromString(objectMapper.readTree(response).path("id").asText());
	}

	private void addMember(
			UUID teamId, TestProfile profile, UUID positionId, LocalDateTime joinedAt
	) {
		jdbcTemplate.update("""
				INSERT INTO team_members (team_id, profile_id, position_id, joined_at)
				VALUES (?, ?, ?, ?)
				""", teamId, UUID.fromString(profile.id()), positionId, joinedAt);
	}

	private void sanction(TestProfile profile) {
		AccountSanction sanction = new AccountSanction();
		sanction.setTargetUserId(UUID.fromString(profile.owner().userId()));
		sanction.setTargetProfileId(UUID.fromString(profile.id()));
		sanction.setType(AccountSanctionType.PERMANENT_BAN);
		sanction.setReason("Test sanction");
		sanction.setCreatedByUserId(UUID.randomUUID());
		sanctionRepository.saveAndFlush(sanction);
	}
}
