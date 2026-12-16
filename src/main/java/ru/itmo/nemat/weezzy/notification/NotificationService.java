package ru.itmo.nemat.weezzy.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.nemat.weezzy.common.dto.CursorPageResponse;
import ru.itmo.nemat.weezzy.notification.dto.NotificationResponse;
import ru.itmo.nemat.weezzy.outbox.OutboxEventService;
import ru.itmo.nemat.weezzy.outbox.payload.NotificationCreatedPayload;
import ru.itmo.nemat.weezzy.user.UserService;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationService {
	private final NotificationRepository repository;
	private final UserService userService;
	private final NotificationCursorCodec cursorCodec;
	private final NotificationProperties properties;
	private final NotificationDetailsService detailsService;
	private final OutboxEventService outboxEventService;
	private final Clock clock;

	@Transactional
	public Notification createIfAbsent(
			UUID recipientUserId,
			NotificationType type,
			Map<String, Object> payload,
			UUID sourceEventId
	) {
		userService.findById(recipientUserId);

		return repository.findByRecipientUserIdAndSourceEventId(
				recipientUserId,
				sourceEventId
		).orElseGet(() -> create(
				recipientUserId,
				type,
				payload,
				sourceEventId
		));
	}

	@Transactional
	public Optional<Notification> createPairNotificationIfAbsent(
			UUID recipientUserId,
			NotificationType type,
			UUID pairProfileId,
			UUID sourceEventId
	) {
		String payloadKey = pairPayloadKey(type);
		userService.findById(recipientUserId);
		repository.lockPair("%s:%s:%s".formatted(recipientUserId, type, pairProfileId));

		Optional<Notification> existing = repository.findByRecipientUserIdAndSourceEventId(
				recipientUserId,
				sourceEventId
		);
		if (existing.isPresent()) {
			return existing;
		}

		LocalDateTime threshold = LocalDateTime.now(clock)
				.minus(properties.pairDedupWindow());
		if (repository.existsPairNotificationSince(
				recipientUserId,
				type.name(),
				pairProfileId.toString(),
				threshold
		)) {
			return Optional.empty();
		}

		return Optional.of(create(
				recipientUserId,
				type,
				Map.<String, Object>of(payloadKey, pairProfileId),
				sourceEventId
		));
	}

	@Transactional(readOnly = true)
	public CursorPageResponse<NotificationResponse> findPage(
			UUID userId,
			String encodedCursor,
			int limit
	) {
		userService.findById(userId);
		NotificationCursor cursor = cursorCodec.decode(encodedCursor);
		PageRequest pageRequest = PageRequest.of(0, limit + 1);

		List<Notification> fetched = cursor == null
				? repository.findFirstPage(userId, pageRequest)
				: repository.findNextPage(
						userId,
						cursor.createdAt(),
						cursor.notificationId(),
						pageRequest
				);

		boolean hasNext = fetched.size() > limit;
		List<Notification> page = fetched.stream().limit(limit).toList();
		String nextCursor = hasNext
				? cursorCodec.encode(toCursor(page.getLast()))
				: null;

		return new CursorPageResponse<>(
				detailsService.toResponses(userId, page),
				nextCursor
		);
	}

	@Transactional(readOnly = true)
	public long countUnread(UUID userId) {
		userService.findById(userId);
		return repository.countByRecipientUserIdAndReadAtIsNull(userId);
	}

	@Transactional
	public NotificationResponse markAsRead(UUID userId, UUID notificationId) {
		userService.findById(userId);
		Notification notification = repository.findByIdAndRecipientUserId(
				notificationId,
				userId
		).orElseThrow(() -> new NotificationNotFoundException(notificationId));

		if (notification.getReadAt() == null) {
			notification.setReadAt(LocalDateTime.now());
		}

		return detailsService.toResponse(userId, notification);
	}

	@Transactional
	public int markAllAsRead(UUID userId) {
		userService.findById(userId);
		return repository.markAllAsRead(userId, LocalDateTime.now());
	}

	private Notification create(
			UUID recipientUserId,
			NotificationType type,
			Map<String, Object> payload,
			UUID sourceEventId
	) {
		Notification notification = new Notification();
		notification.setRecipientUserId(recipientUserId);
		notification.setType(type);
		notification.setPayload(payload);
		notification.setSourceEventId(sourceEventId);
		Notification saved = repository.save(notification);
		if (sendsPush(type)) {
			outboxEventService.publish(
					new NotificationCreatedPayload(saved.getId(), recipientUserId)
			);
		}
		return saved;
	}

	private static boolean sendsPush(NotificationType type) {
		return type != NotificationType.ADMIN_SANCTION
				&& type != NotificationType.ADMIN_SANCTION_REVOKED;
	}

	private static String pairPayloadKey(NotificationType type) {
		return switch (type) {
			case NEW_LIKE -> "sourceProfileId";
			case NEW_MATCH -> "matchedProfileId";
			default -> throw new IllegalArgumentException(
					"Notification type is not deduplicated by profile pair: " + type
			);
		};
	}

	private NotificationCursor toCursor(Notification notification) {
		return new NotificationCursor(
				notification.getCreatedAt(),
				notification.getId()
		);
	}
}
