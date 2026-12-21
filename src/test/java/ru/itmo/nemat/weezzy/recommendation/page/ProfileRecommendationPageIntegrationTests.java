package ru.itmo.nemat.weezzy.recommendation.page;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import ru.itmo.nemat.weezzy.connection.vote.ProfileVoteAction;
import ru.itmo.nemat.weezzy.connection.vote.ProfileVoteService;
import ru.itmo.nemat.weezzy.profile.ProfileNotFoundException;
import ru.itmo.nemat.weezzy.recommendation.InvalidRecommendationCursorException;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationSessionItemResponse;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationSessionPageResponse;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationEntry;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationEntryRepository;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionNotFoundException;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionService;
import ru.itmo.nemat.weezzy.storage.ObjectStorageService;
import ru.itmo.nemat.weezzy.storage.dto.PresignedDownload;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers
@SpringBootTest(properties = {
		"app.lunch.matching.enabled=false", "app.lunch.lifecycle.enabled=false",
		"spring.jpa.open-in-view=false"
})
class ProfileRecommendationPageIntegrationTests {
	@Container
	static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
			DockerImageName.parse("pgvector/pgvector:pg17")
					.asCompatibleSubstituteFor("postgres"));

	@Autowired
	private ProfileRecommendationPageService pages;
	@Autowired
	private ProfileRecommendationSessionService sessions;
	@Autowired
	private ProfileRecommendationEntryRepository entries;
	@Autowired
	private ProfileVoteService votes;
	@Autowired
	private EntityManagerFactory entityManagerFactory;
	@Autowired
	private JdbcTemplate jdbc;
	@MockitoSpyBean
	private ProfileSignalMatchRepository signalMatches;
	@MockitoBean
	private ObjectStorageService storage;
	@MockitoBean
	private Clock clock;

	private LocalDateTime now;
	private UUID viewer;
	private UUID skill;
	private UUID interest;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@BeforeEach
	void setUp() {
		now = LocalDateTime.now().withNano(0);
		setTime(now);
		when(storage.createDownload(anyString())).thenAnswer(invocation ->
				new PresignedDownload("https://storage.test/" + invocation.getArgument(0),
						now.plusMinutes(10)));
		viewer = profile();
		skill = signal("skills");
		interest = signal("interests");
		link(viewer, "skill", skill);
		link(viewer, "interest", interest);
	}

	@Test
	void returnsBackToVotedProfilesWithCurrentVoteAndMatch() {
		List<UUID> people = candidates(5);
		UUID liked = people.get(0);
		UUID passed = people.get(1);
		votes.vote(liked, viewer, ProfileVoteAction.LIKE);
		UUID session = session(2);
		var first = page(session, null);
		assertTargets(first, people.subList(0, 2));
		assertThat(first.items()).allSatisfy(item -> {
			assertThat(item.myVote()).isNull();
			assertThat(item.matched()).isFalse();
		});

		votes.vote(viewer, liked, ProfileVoteAction.LIKE);
		votes.vote(viewer, passed, ProfileVoteAction.PASS);
		var second = page(session, first.nextCursor());
		assertTargets(second, people.subList(2, 4));
		var back = page(session, second.previousCursor());

		assertThat(back.items()).extracting(RecommendationSessionItemResponse::entryId)
				.containsExactlyElementsOf(first.items().stream()
						.map(RecommendationSessionItemResponse::entryId).toList());
		assertThat(back.items()).extracting(RecommendationSessionItemResponse::myVote)
				.containsExactly(ProfileVoteAction.LIKE, ProfileVoteAction.PASS);
		assertThat(back.items()).extracting(RecommendationSessionItemResponse::matched)
				.containsExactly(true, false);

		votes.removeVote(viewer, liked);
		votes.removeVote(viewer, passed);
		assertThat(page(session, back.pageCursor())).isEqualTo(first);
	}

	@Test
	void walksForwardAndBackwardWithStableWindowsAndEdges() {
		List<UUID> people = candidates(5);
		UUID session = session(2);

		var first = page(session, null);
		var second = page(session, first.nextCursor());
		var third = page(session, second.nextCursor());

		assertTargets(third, people.subList(4, 5));
		assertThat(first.previousCursor()).isNull();
		assertThat(third.nextCursor()).isNull();
		assertThat(first.entryCount()).isEqualTo(5);
		assertThat(first.pageSize()).isEqualTo(2);
		assertThat(first.snapshotLimited()).isFalse();
		assertThat(first.createdAt()).isEqualTo(now);
		assertThat(first.expiresAt()).isEqualTo(now.plusDays(1));
		assertThat(page(session, third.previousCursor())).isEqualTo(second);
		assertThat(page(session, second.previousCursor())).isEqualTo(first);
		assertThat(page(session, second.pageCursor())).isEqualTo(second);
	}

	@Test
	void cardsContainScoreSignalsAndPhotosWithoutContacts() {
		List<UUID> people = candidates(3);
		link(people.get(1), "interest", interest);
		photo(people.get(0));
		UUID secondSkill = signal("skills");
		link(viewer, "skill", secondSkill);
		link(people.get(2), "skill", secondSkill);

		var page = page(session(20), null);

		assertTargets(page, List.of(people.get(2), people.get(1), people.get(0)));
		assertThat(page.items()).extracting(RecommendationSessionItemResponse::score)
				.containsExactly(6, 5, 3);
		assertThat(page.items()).extracting(RecommendationSessionItemResponse::matchedSkills)
				.containsExactly(
						List.of(skill.toString(), secondSkill.toString()).stream().sorted().toList(),
						List.of(skill.toString()),
						List.of(skill.toString()));
		assertThat(page.items()).extracting(RecommendationSessionItemResponse::matchedInterests)
				.containsExactly(List.of(), List.of(interest.toString()), List.of());
		assertThat(page.items()).extracting(item -> item.reason().scoreBreakdown().skills())
				.containsExactly(6, 3, 3);
		assertThat(page.items()).extracting(item -> item.reason().matchedCounts().interests())
				.containsExactly(0, 1, 0);
		assertThat(page.items()).extracting(item -> item.profile().photos().size())
				.containsExactly(0, 0, 1);
		assertThat(page.items()).extracting(item -> item.profile().telegram())
				.containsOnlyNulls();
	}

	@Test
	void signalChangesUpdateCardsButNotOrder() {
		List<UUID> people = candidates(2);
		UUID session = session(20);
		link(people.getLast(), "interest", interest);
		jdbc.update("DELETE FROM profile_skills WHERE profile_id = ?", people.getFirst());

		var page = page(session, null);

		assertTargets(page, people);
		assertThat(page.items()).extracting(RecommendationSessionItemResponse::score)
				.containsExactly(0, 5);
		assertThat(page.items().getFirst().matchedSkills()).isEmpty();
		assertThat(page.items().getLast().reason().matchedCounts().interests()).isEqualTo(1);
	}

	@ParameterizedTest
	@ValueSource(strings = {"hidden", "deleted", "banned", "blocked", "blocker"})
	void unavailableProfilesAreSkippedWithoutShiftingWindows(String reason) {
		List<UUID> people = candidates(4);
		UUID unavailable = people.get(1);
		UUID session = session(2);
		switch (reason) {
			case "hidden" -> status(unavailable, "HIDDEN");
			case "deleted" -> status(unavailable, "DELETED");
			case "banned" -> ban(unavailable);
			case "blocked" -> block(viewer, unavailable);
			case "blocker" -> block(unavailable, viewer);
			default -> throw new IllegalArgumentException(reason);
		}

		var first = page(session, null);

		assertTargets(first, people.subList(0, 1));
		assertTargets(page(session, first.nextCursor()), people.subList(2, 4));
		assertThat(entry(session, 1).getFirstDeliveredAt()).isNull();
	}

	@Test
	void emptyWindowKeepsCursorsAndCanBecomeAvailableAgain() {
		List<UUID> people = candidates(3);
		UUID session = session(1);
		UUID middle = people.get(1);
		status(middle, "HIDDEN");

		var empty = page(session, page(session, null).nextCursor());

		assertThat(empty.items()).isEmpty();
		assertTargets(page(session, empty.nextCursor()), people.subList(2, 3));
		assertTargets(page(session, empty.previousCursor()), people.subList(0, 1));
		status(middle, "ACTIVE");
		assertTargets(page(session, empty.pageCursor()), List.of(middle));
	}

	@Test
	void physicallyDeletedTargetKeepsItsSlot() {
		List<UUID> people = candidates(2);
		UUID session = session(20);
		jdbc.update("DELETE FROM profiles WHERE id = ?", people.getFirst());

		var page = page(session, null);

		assertTargets(page, people.subList(1, 2));
		assertThat(page.entryCount()).isEqualTo(2);
	}

	@Test
	void deliveryIsRecordedOnceAndIsNotAnImpression() {
		List<UUID> people = candidates(3);
		UUID session = session(2);
		page(session, null);
		setTime(now.plusHours(1));
		var first = page(session, null);

		assertThat(entry(session, 0).getFirstDeliveredAt()).isEqualTo(now);
		assertThat(entry(session, 1).getFirstDeliveredAt()).isEqualTo(now);
		assertThat(entry(session, 2).getFirstDeliveredAt()).isNull();
		page(session, first.nextCursor());
		assertThat(entry(session, 2).getFirstDeliveredAt()).isEqualTo(now.plusHours(1));
		assertThat(entries.findWindow(session, 0, 3))
				.extracting(ProfileRecommendationEntry::getFirstShownAt).containsOnlyNulls();
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM profile_recommendation_impressions
				WHERE source_profile_id = ?
				""", Long.class, viewer)).isZero();
		assertTargets(page(session(20), null), people);
	}

	@Test
	void emptySessionIsReadable() {
		var page = page(session(20), null);

		assertThat(page.items()).isEmpty();
		assertThat(page.nextCursor()).isNull();
		assertThat(page.previousCursor()).isNull();
		assertThat(page(page.sessionId(), page.pageCursor())).isEqualTo(page);
	}

	@Test
	void foreignMissingAndExpiredSessionsAreHiddenBeforeCursorValidation() {
		candidates(1);
		UUID session = session(20);
		UUID stranger = profile();

		assertThatThrownBy(() -> pages.findForProfile(stranger, session, "invalid"))
				.isInstanceOf(ProfileRecommendationSessionNotFoundException.class);
		assertThatThrownBy(() -> page(UUID.randomUUID(), "invalid"))
				.isInstanceOf(ProfileRecommendationSessionNotFoundException.class);
		assertThatThrownBy(() -> page(session, "invalid"))
				.isInstanceOf(InvalidRecommendationCursorException.class);
		String otherCursor = page(session(20), null).pageCursor();
		assertThatThrownBy(() -> page(session, otherCursor))
				.isInstanceOf(InvalidRecommendationCursorException.class);
		setTime(now.plusDays(1).minusNanos(1000));
		assertThat(page(session, null).items()).hasSize(1);
		setTime(now.plusDays(1));
		assertThatThrownBy(() -> page(session, "invalid"))
				.isInstanceOf(ProfileRecommendationSessionNotFoundException.class);
	}

	@Test
	void sanctionedOwnerCannotReadPages() {
		candidates(1);
		UUID session = session(20);
		ban(viewer);

		assertThatThrownBy(() -> page(session, null))
				.isInstanceOf(ProfileNotFoundException.class);
		assertThat(entry(session, 0).getFirstDeliveredAt()).isNull();
	}

	@Test
	void queryCountIsConstantForOneAndFiftyCards() {
		List<UUID> people = candidates(51);
		for (UUID person : people) {
			user(person);
			photo(person);
			link(person, "interest", interest);
			votes.vote(person, viewer, ProfileVoteAction.LIKE);
		}
		UUID full = session(50);
		UUID single = session(1);
		people.forEach(person -> votes.vote(viewer, person, ProfileVoteAction.LIKE));
		var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		try {
			clearInvocations(signalMatches);
			statistics.clear();
			assertThat(page(single, null).items()).hasSize(1);
			long count = statistics.getPrepareStatementCount();
			statistics.clear();
			var page = page(full, null);

			assertThat(page.items()).hasSize(50).allSatisfy(item -> {
				assertThat(item.profile().photos()).hasSize(1);
				assertThat(item.matchedSkills()).hasSize(1);
				assertThat(item.matchedInterests()).hasSize(1);
				assertThat(item.myVote()).isEqualTo(ProfileVoteAction.LIKE);
				assertThat(item.matched()).isTrue();
			});
			assertThat(statistics.getPrepareStatementCount()).isEqualTo(count);
			assertThat(count).isLessThanOrEqualTo(11);
			verify(signalMatches, times(2)).findMatches(any(), any());
		} finally {
			statistics.setStatisticsEnabled(false);
		}
	}

	private RecommendationSessionPageResponse page(UUID session, String cursor) {
		return pages.findForProfile(viewer, session, cursor);
	}

	private UUID session(int pageSize) {
		return sessions.createForProfile(viewer, UUID.randomUUID(), pageSize, null)
				.sessionId();
	}

	private ProfileRecommendationEntry entry(UUID session, int ordinal) {
		return entries.findWindow(session, ordinal, ordinal + 1).getFirst();
	}

	private void assertTargets(RecommendationSessionPageResponse page, List<UUID> expected) {
		assertThat(page.items()).extracting(item -> item.profile().id())
				.containsExactlyElementsOf(expected);
	}

	private List<UUID> candidates(int count) {
		List<UUID> ids = new ArrayList<>();
		for (int index = 0; index < count; index++) {
			UUID id = profile();
			link(id, "skill", skill);
			ids.add(id);
		}
		return ids.stream().sorted(Comparator.comparing(UUID::toString)).toList();
	}

	private UUID profile() {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO profiles
				(id, username, display_name, telegram, status, created_at, updated_at)
				VALUES (?, LEFT(MD5(random()::text), 20), 'Person', '@person', 'ACTIVE', ?, ?)
				""", id, now, now);
		return id;
	}

	private UUID signal(String table) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO " + table + " (id, name, created_at) VALUES (?, ?, ?)",
				id, id.toString(), now);
		return id;
	}

	private void link(UUID profileId, String signal, UUID signalId) {
		jdbc.update("INSERT INTO profile_" + signal + "s (profile_id, " + signal
				+ "_id, created_at) VALUES (?, ?, ?)", profileId, signalId, now);
	}

	private void photo(UUID profileId) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO profile_photos
				(id, profile_id, object_key, content_type, size_bytes, is_avatar, status)
				VALUES (?, ?, ?, 'image/jpeg', 100, TRUE, 'READY')
				""", id, profileId, id.toString());
	}

	private void status(UUID profileId, String status) {
		jdbc.update("UPDATE profiles SET status = ? WHERE id = ?", status, profileId);
	}

	private void block(UUID blocker, UUID blocked) {
		jdbc.update("INSERT INTO profile_blocks VALUES (?, ?, ?)", blocker, blocked, now);
	}

	private UUID user(UUID profileId) {
		UUID user = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO users (id, email, password_hash, role, created_at)
				VALUES (?, ?, 'unused', 'USER', ?)
				""", user, user + "@test.local", now);
		jdbc.update("UPDATE profiles SET user_id = ? WHERE id = ?", user, profileId);
		return user;
	}

	private void ban(UUID profileId) {
		UUID user = user(profileId);
		jdbc.update("""
				INSERT INTO account_sanctions
				(id, target_user_id, type, status, reason, created_by_user_id,
				 created_at, updated_at)
				VALUES (?, ?, 'PERMANENT_BAN', 'ACTIVE', 'Test', ?, ?, ?)
				""", UUID.randomUUID(), user, user, now, now);
	}

	private void setTime(LocalDateTime value) {
		ZoneId zone = ZoneId.systemDefault();
		when(clock.getZone()).thenReturn(zone);
		when(clock.instant()).thenReturn(value.atZone(zone).toInstant());
	}
}
