package ru.itmo.nemat.weezzy.profile.username;

import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.nemat.weezzy.profile.Profile;
import ru.itmo.nemat.weezzy.profile.ProfileRepository;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UsernameService {
	private static final String UNIQUE_INDEX = "uq_profiles_username";

	private final ProfileRepository profileRepository;
	private final UsernameProperties properties;

	@Transactional(readOnly = true)
	public boolean isAvailableForUser(UUID userId, String username) {
		return isAvailable(
				profileRepository.findIdByUserId(userId).orElse(null),
				username
		);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public Profile saveNew(Profile profile) {
		if (profile.getUsername() != null) {
			ensureAvailable(null, profile.getUsername());
		}
		return saveAndFlush(profile);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void change(Profile profile, String username) {
		if (username.equals(profile.getUsername())) {
			return;
		}
		LocalDateTime now = LocalDateTime.now();
		ensureChangeAllowed(profile, now);
		ensureAvailable(profile.getId(), username);
		profile.setUsername(username);
		profile.setUsernameChangedAt(now);
		saveAndFlush(profile);
	}

	private void ensureChangeAllowed(Profile profile, LocalDateTime now) {
		if (profile.getUsernameChangedAt() == null) {
			return;
		}
		LocalDateTime availableAt =
				profile.getUsernameChangedAt().plus(properties.changeCooldown());
		if (now.isBefore(availableAt)) {
			throw new UsernameChangeCooldownException(availableAt);
		}
	}

	private void ensureAvailable(UUID profileId, String username) {
		if (!isAvailable(profileId, username)) {
			throw new UsernameUnavailableException(username);
		}
	}

	private boolean isAvailable(UUID profileId, String username) {
		return !Usernames.isReserved(username)
				&& profileRepository.findIdByUsername(username)
						.map(ownerId -> ownerId.equals(profileId))
						.orElse(true);
	}

	private Profile saveAndFlush(Profile profile) {
		try {
			return profileRepository.saveAndFlush(profile);
		} catch (DataIntegrityViolationException exception) {
			if (exception.getCause() instanceof ConstraintViolationException violation
					&& UNIQUE_INDEX.equals(violation.getConstraintName())) {
				throw new UsernameUnavailableException(profile.getUsername());
			}
			throw exception;
		}
	}
}
