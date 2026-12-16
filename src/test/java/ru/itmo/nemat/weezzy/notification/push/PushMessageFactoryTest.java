package ru.itmo.nemat.weezzy.notification.push;

import org.junit.jupiter.api.Test;
import ru.itmo.nemat.weezzy.notification.NotificationType;
import ru.itmo.nemat.weezzy.notification.dto.NotificationLocationResponse;
import ru.itmo.nemat.weezzy.notification.dto.NotificationProfileResponse;
import ru.itmo.nemat.weezzy.notification.dto.NotificationResponse;
import ru.itmo.nemat.weezzy.notification.dto.NotificationTeamResponse;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PushMessageFactoryTest {
	private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	private final PushMessageFactory factory = new PushMessageFactory();
	private final NotificationProfileResponse anna =
			new NotificationProfileResponse(UUID.randomUUID(), "Anna", null);
	private final NotificationTeamResponse team =
			new NotificationTeamResponse(UUID.randomUUID(), "Rocket", UUID.randomUUID(), "Backend");
	private final NotificationLocationResponse location =
			new NotificationLocationResponse(UUID.randomUUID(), "Кронверкский");

	@Test
	void likeAndMatchNeedAvailableProfile() {
		PushMessage like = factory.create(notification(NotificationType.NEW_LIKE, Map.of(), anna, null, null))
				.orElseThrow();

		assertThat(like).isEqualTo(new PushMessage(
				"Новый лайк",
				"Anna",
				ID.toString(),
				Map.of("notificationId", ID.toString(), "type", "NEW_LIKE")
		));
		assertThat(factory.create(notification(NotificationType.NEW_MATCH, Map.of(), anna, null, null)))
				.get().extracting(PushMessage::body)
				.isEqualTo("Anna — симпатия взаимна, напишите в Telegram");
		assertThat(factory.create(notification(NotificationType.NEW_LIKE, Map.of(), null, null, null)))
				.isEmpty();
		assertThat(factory.create(notification(NotificationType.NEW_MATCH, Map.of(), null, null, null)))
				.isEmpty();
	}

	@Test
	void teamNotificationsUseTeamAndCounterpart() {
		assertThat(text(NotificationType.TEAM_APPLICATION_RECEIVED, Map.of(), anna, team))
				.isEqualTo("Новый отклик|Anna · Rocket · Backend");
		assertThat(text(NotificationType.TEAM_APPLICATION_ACCEPTED, Map.of(), null, team))
				.isEqualTo("Отклик принят|Rocket · Backend");
		assertThat(text(NotificationType.TEAM_APPLICATION_DECLINED, Map.of(), null, team))
				.isEqualTo("Отклик отклонён|Rocket · Backend");
		assertThat(text(NotificationType.TEAM_APPLICATION_WITHDRAWN, Map.of(), anna, null))
				.isEqualTo("Отклик отозван|Anna");
		assertThat(text(NotificationType.TEAM_INVITATION_RECEIVED, Map.of(), null, team))
				.isEqualTo("Приглашение в команду|Rocket · Backend");
		assertThat(text(NotificationType.TEAM_INVITATION_ACCEPTED, Map.of(), anna, team))
				.isEqualTo("Приглашение принято|Anna · Rocket · Backend");
		assertThat(text(NotificationType.TEAM_INVITATION_DECLINED, Map.of(), null, null))
				.isEqualTo("Приглашение отклонено|null");
		assertThat(text(NotificationType.TEAM_INVITATION_CANCELLED, Map.of(), null, team))
				.isEqualTo("Приглашение отозвано|Rocket · Backend");
	}

	@Test
	void lunchNotificationsFormatLocationAndTime() {
		PushMessage formed = factory.create(notification(
				NotificationType.LUNCH_GROUP_FORMED,
				Map.of("timeSlot", "2026-12-18T13:05:00"),
				null, null, location
		)).orElseThrow();
		PushMessage cancelled = factory.create(notification(
				NotificationType.LUNCH_GROUP_CANCELLED,
				Map.of("timeSlot", LocalDateTime.of(2026, 1, 2, 9, 30)),
				null, null, null
		)).orElseThrow();
		PushMessage extension = factory.create(notification(
				NotificationType.LUNCH_EXTENSION_REQUESTED,
				Map.of("targetTimeSlot", "2026-12-18T13:30:00", "timeSlot", "broken"),
				null, null, location
		)).orElseThrow();

		assertThat(formed.title()).isEqualTo("Компания на обед найдена");
		assertThat(formed.body()).isEqualTo("Кронверкский · 18.12 в 13:05");
		assertThat(cancelled.body()).isEqualTo("02.01 в 09:30");
		assertThat(extension.body()).isEqualTo("Кронверкский · можно перейти на 18.12 в 13:30");
	}

	@Test
	void reportDecisionIsPushedAndSanctionsAreNot() {
		assertThat(text(
				NotificationType.REPORT_DECISION,
				Map.of("status", "REJECTED", "decision", "Нарушений нет"),
				anna,
				null
		)).isEqualTo("Жалоба отклонена|Anna · Нарушений нет");
		assertThat(text(NotificationType.REPORT_DECISION, Map.of("status", "RESOLVED"), null, null))
				.isEqualTo("Жалоба рассмотрена|null");
		assertThat(factory.create(notification(NotificationType.ADMIN_SANCTION, Map.of(), null, null, null)))
				.isEmpty();
		assertThat(factory.create(notification(
				NotificationType.ADMIN_SANCTION_REVOKED, Map.of(), null, null, null
		))).isEmpty();
	}

	private String text(
			NotificationType type,
			Map<String, Object> payload,
			NotificationProfileResponse profile,
			NotificationTeamResponse team
	) {
		PushMessage message = factory.create(notification(type, payload, profile, team, null))
				.orElseThrow();
		return message.title() + "|" + message.body();
	}

	private static NotificationResponse notification(
			NotificationType type,
			Map<String, Object> payload,
			NotificationProfileResponse profile,
			NotificationTeamResponse team,
			NotificationLocationResponse location
	) {
		return new NotificationResponse(
				ID, type, payload, null, LocalDateTime.of(2026, 12, 18, 10, 0),
				profile, team, location
		);
	}
}
