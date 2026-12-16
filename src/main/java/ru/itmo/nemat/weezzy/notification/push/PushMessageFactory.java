package ru.itmo.nemat.weezzy.notification.push;

import org.springframework.stereotype.Component;
import ru.itmo.nemat.weezzy.notification.dto.NotificationLocationResponse;
import ru.itmo.nemat.weezzy.notification.dto.NotificationProfileResponse;
import ru.itmo.nemat.weezzy.notification.dto.NotificationResponse;
import ru.itmo.nemat.weezzy.notification.dto.NotificationTeamResponse;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Component
public class PushMessageFactory {
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd.MM 'в' HH:mm");

	public Optional<PushMessage> create(NotificationResponse notification) {
		String name = Optional.ofNullable(notification.profile())
				.map(NotificationProfileResponse::displayName)
				.orElse(null);
		String team = teamLine(notification.team());
		return Optional.ofNullable(switch (notification.type()) {
			case NEW_LIKE -> name == null ? null : text("Новый лайк", name);
			case NEW_MATCH -> name == null ? null
					: text("Новый матч", name + " — симпатия взаимна, напишите в Telegram");
			case REPORT_DECISION -> text(
					"REJECTED".equals(string(notification, "status"))
							? "Жалоба отклонена" : "Жалоба рассмотрена",
					join(name, string(notification, "decision"))
			);
			case ADMIN_SANCTION, ADMIN_SANCTION_REVOKED -> null;
			case LUNCH_GROUP_FORMED -> text("Компания на обед найдена", lunchLine(notification));
			case LUNCH_GROUP_CANCELLED -> text("Обед отменён", lunchLine(notification));
			case LUNCH_EXTENSION_REQUESTED -> text(
					"Продлить поиск обеда?",
					join(
							location(notification.location()),
							time(notification, "targetTimeSlot")
									.map(value -> "можно перейти на " + value)
									.orElse(null)
					)
			);
			case TEAM_INVITATION_RECEIVED -> text("Приглашение в команду", team);
			case TEAM_INVITATION_ACCEPTED -> text("Приглашение принято", join(name, team));
			case TEAM_INVITATION_DECLINED -> text("Приглашение отклонено", join(name, team));
			case TEAM_INVITATION_CANCELLED -> text("Приглашение отозвано", team);
			case TEAM_APPLICATION_RECEIVED -> text("Новый отклик", join(name, team));
			case TEAM_APPLICATION_ACCEPTED -> text("Отклик принят", team);
			case TEAM_APPLICATION_DECLINED -> text("Отклик отклонён", team);
			case TEAM_APPLICATION_WITHDRAWN -> text("Отклик отозван", join(name, team));
		}).map(text -> new PushMessage(
				text.title(),
				text.body(),
				notification.id().toString(),
				Map.of(
						"notificationId", notification.id().toString(),
						"type", notification.type().name()
				)
		));
	}

	private static Text text(String title, String body) {
		return new Text(title, body);
	}

	private static String teamLine(NotificationTeamResponse team) {
		return team == null ? null : join(team.name(), team.positionName());
	}

	private static String lunchLine(NotificationResponse notification) {
		return join(
				location(notification.location()),
				time(notification, "timeSlot").orElse(null)
		);
	}

	private static String location(NotificationLocationResponse location) {
		return location == null ? null : location.name();
	}

	private static Optional<String> time(NotificationResponse notification, String key) {
		Object raw = notification.payload() == null ? null : notification.payload().get(key);
		if (raw instanceof LocalDateTime dateTime) {
			return Optional.of(dateTime.format(TIME));
		}
		String value = string(notification, key);
		if (value == null) {
			return Optional.empty();
		}
		try {
			return Optional.of(LocalDateTime.parse(value).format(TIME));
		} catch (DateTimeParseException exception) {
			return Optional.empty();
		}
	}

	private static String string(NotificationResponse notification, String key) {
		Object value = notification.payload() == null ? null : notification.payload().get(key);
		return value instanceof String text && !text.isBlank() ? text : null;
	}

	private static String join(String... parts) {
		String joined = Arrays.stream(parts)
				.filter(Objects::nonNull)
				.filter(part -> !part.isBlank())
				.collect(Collectors.joining(" · "));
		return joined.isEmpty() ? null : joined;
	}

	private record Text(String title, String body) {
	}
}
