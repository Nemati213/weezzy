package ru.itmo.nemat.weezzy.profile;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.nemat.weezzy.onboarding.OnboardingService;
import ru.itmo.nemat.weezzy.profile.dto.CreateProfileRequest;
import ru.itmo.nemat.weezzy.profile.dto.UpdateProfileRequest;
import ru.itmo.nemat.weezzy.profile.username.UsernameService;
import ru.itmo.nemat.weezzy.user.AccountAccessService;
import ru.itmo.nemat.weezzy.user.User;
import ru.itmo.nemat.weezzy.user.UserService;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProfileService {
	private final ProfileRepository profileRepository;
	private final UserService userService;
	private final OnboardingService onboardingService;
	private final AccountAccessService accountAccessService;
	private final UsernameService usernameService;

	@Transactional
	public Profile create(CreateProfileRequest request) {
		return usernameService.saveNew(buildProfile(request));
	}

	@Transactional
	public Profile createForUser(UUID userId, CreateProfileRequest request) {
		if (profileRepository.existsByUserId(userId)) {
			throw new ProfileAlreadyExistsForUserException(userId);
		}

		User user = userService.findById(userId);
		Profile profile = new Profile();
		profile.setUser(user);
		copyCreateFields(profile, request);

		return usernameService.saveNew(profile);
	}

	@Transactional(readOnly = true)
	public List<Profile> findAllByIds(Collection<UUID> profileIds) {
		return profileRepository.findAllById(profileIds);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public List<Profile> findAllByIdsForUpdate(Collection<UUID> profileIds) {
		if (profileIds.isEmpty()) {
			return List.of();
		}
		List<Profile> profiles = profileRepository.findAllByIdForUpdate(profileIds);
		Set<UUID> foundIds = profiles.stream().map(Profile::getId)
				.collect(Collectors.toSet());
		for (UUID profileId : profileIds) {
			if (!foundIds.contains(profileId)) {
				throw new ProfileNotFoundException(profileId);
			}
		}
		return profiles;
	}

	private Profile buildProfile(CreateProfileRequest request) {
		Profile profile = new Profile();
		copyCreateFields(profile, request);

		return profile;
	}

	private void copyCreateFields(Profile profile, CreateProfileRequest request) {
		profile.setDisplayName(request.displayName());
		profile.setUsername(request.username());
		profile.setBio(request.bio());
		profile.setTelegram(request.telegram());
		profile.setFaculty(request.faculty());
		profile.setStudyProgram(request.studyProgram());
		profile.setCourse(request.course());
	}

	public Profile findById(UUID id) {
		return profileRepository.findById(id)
				.orElseThrow(() -> new ProfileNotFoundException(id));
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public Profile findByIdForUpdate(UUID id) {
		return profileRepository.findByIdForUpdate(id)
				.orElseThrow(() -> new ProfileNotFoundException(id));
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public Profile findByUserIdForUpdate(UUID userId) {
		return profileRepository.findByUserIdForUpdate(userId)
				.orElseThrow(() -> new ProfileNotFoundException(userId));
	}

	public Profile findByUserId(UUID userId) {
		return profileRepository.findByUserId(userId).orElseThrow(() -> new ProfileNotFoundException(userId));
	}

	@Transactional(readOnly = true)
	public UUID findIdByUserId(UUID userId) {
		return findOptionalIdByUserId(userId)
				.orElseThrow(() -> new ProfileNotFoundException(userId));
	}

	@Transactional(readOnly = true)
	public Optional<UUID> findOptionalIdByUserId(UUID userId) {
		return profileRepository.findIdByUserId(userId);
	}

	@Transactional(readOnly = true)
	public Optional<UUID> findOptionalOwnerUserId(UUID profileId) {
		return profileRepository.findOwnerUserId(profileId);
	}

	@Transactional(readOnly = true)
	public Optional<Profile> findOptionalByUserId(UUID userId) {
		return profileRepository.findByUserId(userId);
	}

	@Transactional(readOnly = true)
	public List<Profile> findAll() {
		return profileRepository.findAllVisible(LocalDateTime.now());
	}

	@Transactional(readOnly = true)
	public Page<Profile> findAll(Pageable pageable) {
		return profileRepository.findAllVisible(LocalDateTime.now(), pageable);
	}

	@Transactional(readOnly = true)
	public Profile findVisibleById(UUID profileId) {
		Profile profile = findById(profileId);
		ensureOwnerAccessAllowed(profile);
		return profile;
	}

	@Transactional(readOnly = true)
	public Optional<Profile> findOptionalVisibleByUsername(String username) {
		return profileRepository.findByUsername(username)
				.filter(profile -> profile.getStatus() == ProfileStatus.ACTIVE)
				.filter(this::isOwnerAccessAllowed);
	}

	@Transactional(readOnly = true)
	public void ensureOwnerAccessAllowed(UUID profileId) {
		ensureOwnerAccessAllowed(findById(profileId));
	}

	@Transactional(readOnly = true)
	public void ensureActive(UUID profileId) {
		Profile profile = findById(profileId);
		if (profile.getStatus() == ProfileStatus.DELETED) {
			throw new DeletedProfileInteractionException(profileId);
		}
	}

	@Transactional(readOnly = true)
	public Profile findNotDeletedById(UUID profileId) {
		Profile profile = findById(profileId);
		if (profile.getStatus() == ProfileStatus.DELETED) {
			throw new DeletedProfileInteractionException(profile.getId());
		}
		return profile;
	}

	@Transactional
	public Profile update(UUID id, UpdateProfileRequest request) {
		Profile profile = findByIdForUpdate(id);
		applyUpdate(profile, request);

		return profileRepository.save(profile);
	}

	@Transactional
	public Profile updateForUser(UUID userId, UpdateProfileRequest request) {
		Profile profile = profileRepository.findByUserIdForUpdate(userId)
				.orElseThrow(() -> new ProfileNotFoundException(userId));
		applyUpdate(profile, request);

		return profileRepository.save(profile);
	}

	private void applyUpdate(Profile profile, UpdateProfileRequest request) {
		if (request.status() == ProfileStatus.DELETED) {
			throw new DeletedProfileInteractionException(profile.getId());
		}
		if (request.username() != null) {
			usernameService.change(profile, request.username());
		}
		if (request.displayName() != null) {
			profile.setDisplayName(request.displayName());
		}
		if (request.bio() != null) {
			profile.setBio(request.bio());
		}
		if (request.telegram() != null) {
			profile.setTelegram(request.telegram());
		}
		if (request.faculty() != null) {
			profile.setFaculty(request.faculty());
		}
		if (request.studyProgram() != null) {
			profile.setStudyProgram(request.studyProgram());
		}
		if (request.course() != null) {
			profile.setCourse(request.course());
		}

		if (request.status() == ProfileStatus.ACTIVE) {
			onboardingService.validateActivationAllowed(profile);
			profile.setStatus(request.status());
			return;
		}
		if (request.status() != null) {
			profile.setStatus(request.status());
		}
		onboardingService.moveToDraftIfIncomplete(profile);
	}

	private void ensureOwnerAccessAllowed(Profile profile) {
		if (!isOwnerAccessAllowed(profile)) {
			throw new ProfileNotFoundException(profile.getId());
		}
	}

	private boolean isOwnerAccessAllowed(Profile profile) {
		return profile.getUser() == null
				|| accountAccessService.isAccessAllowed(profile.getUser().getId());
	}
}
