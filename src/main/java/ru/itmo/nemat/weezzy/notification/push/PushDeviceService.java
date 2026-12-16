package ru.itmo.nemat.weezzy.notification.push;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.nemat.weezzy.notification.push.dto.RegisterPushDeviceRequest;
import ru.itmo.nemat.weezzy.user.UserService;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PushDeviceService {
	private final PushDeviceRepository repository;
	private final UserService userService;
	private final PushProperties properties;
	private final Clock clock;

	@Transactional
	public void register(UUID userId, RegisterPushDeviceRequest request) {
		userService.findById(userId);
		repository.upsert(
				UUID.randomUUID(),
				userId,
				request.token(),
				request.platform().name(),
				LocalDateTime.now(clock)
		);
		repository.deleteOldest(userId, properties.maxDevicesPerUser());
	}

	@Transactional
	public void unregister(UUID userId, String token) {
		repository.deleteByUserIdAndToken(userId, token);
	}

	@Transactional
	public void unregisterAll(UUID userId) {
		repository.deleteAllByUserId(userId);
	}

	@Transactional(readOnly = true)
	public List<PushDevice> findDevices(UUID userId) {
		return repository.findAllByUserIdOrderByUpdatedAtDescIdDesc(userId);
	}

	@Transactional
	public void removeToken(String token) {
		repository.deleteByToken(token);
	}
}
