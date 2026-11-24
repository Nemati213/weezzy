package ru.itmo.nemat.weezzy.team;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.nemat.weezzy.common.dto.PageResponse;
import ru.itmo.nemat.weezzy.profile.Profile;
import ru.itmo.nemat.weezzy.profile.ProfileService;
import ru.itmo.nemat.weezzy.profile.ProfileStatus;
import ru.itmo.nemat.weezzy.profile.lock.AccountProfileLockService;
import ru.itmo.nemat.weezzy.profile.photo.ProfilePhotoService;
import ru.itmo.nemat.weezzy.profile.photo.dto.ProfilePhotoResponse;
import ru.itmo.nemat.weezzy.team.dto.CreateTeamRequest;
import ru.itmo.nemat.weezzy.team.dto.TeamMemberResponse;
import ru.itmo.nemat.weezzy.team.dto.TeamMembershipResponse;
import ru.itmo.nemat.weezzy.team.dto.TeamResponse;
import ru.itmo.nemat.weezzy.team.dto.UpdateTeamRequest;
import ru.itmo.nemat.weezzy.team.invitation.TeamInvitationService;
import ru.itmo.nemat.weezzy.team.member.TeamMember;
import ru.itmo.nemat.weezzy.team.member.TeamMemberId;
import ru.itmo.nemat.weezzy.team.member.TeamMemberRepository;
import ru.itmo.nemat.weezzy.team.member.TeamMemberService;
import ru.itmo.nemat.weezzy.team.member.TeamMemberVisibilityService;
import ru.itmo.nemat.weezzy.team.position.TeamPositionService;
import ru.itmo.nemat.weezzy.user.AccountAccessService;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TeamService {
	private final TeamRepository teamRepository;
	private final TeamMemberRepository memberRepository;
	private final ProfileService profileService;
	private final AccountAccessService accountAccessService;
	private final TeamMemberVisibilityService memberVisibilityService;
	private final ProfilePhotoService photoService;
	private final TeamAccessService accessService;
	private final AccountProfileLockService lockService;
	private final TeamInvitationService invitationService;
	private final TeamPositionService positionService;
	private final TeamMemberService memberService;

	@Transactional
	public TeamResponse createForUser(UUID userId, CreateTeamRequest request) {
		UUID ownerId = profileService.findIdByUserId(userId);
		lockService.lock(List.of(ownerId), userId);
		Profile owner = profileService.findById(ownerId);
		accountAccessService.ensureAccessAllowed(userId);
		if (owner.getStatus() != ProfileStatus.ACTIVE) {
			throw new TeamProfileNotActiveException(owner.getId());
		}

		Team team = new Team();
		team.setOwnerProfile(owner);
		team.setName(request.name().strip());
		team.setPurpose(request.purpose().strip());
		team.setDescription(normalizeDescription(request.description()));
		teamRepository.save(team);

		TeamMember member = new TeamMember();
		member.setId(new TeamMemberId(team.getId(), owner.getId()));
		member.setTeam(team);
		member.setProfile(owner);
		member.setPosition(positionService.createFounderPosition(team, request.ownerPositionName()));
		member = memberRepository.saveAndFlush(member);
		return toResponse(team, List.of(member));
	}

	@Transactional(readOnly = true)
	public TeamResponse findByIdForUser(UUID userId, UUID teamId) {
		Team team = accessService.requireVisibleForUser(userId, teamId);
		UUID viewerProfileId = profileService.findOptionalByUserId(userId)
				.map(Profile::getId)
				.orElse(null);
		List<TeamMember> members = memberVisibilityService.filter(
				memberRepository.findByTeamIdOrderByJoinedAtAscProfileIdAsc(teamId),
				viewerProfileId
		);
		if (members.stream().noneMatch(member -> member.getProfile().getId()
				.equals(team.getOwnerProfile().getId()))) {
			throw new TeamNotFoundException(teamId);
		}
		return toResponse(team, members);
	}

	@Transactional(readOnly = true)
	public PageResponse<TeamMembershipResponse> findOwnForUser(
			UUID userId, TeamStatus status, Pageable pageable
	) {
		accountAccessService.ensureAccessAllowed(userId);
		Page<TeamMember> memberships = memberRepository.findOwn(
				profileService.findIdByUserId(userId), status, pageable
		);
		List<UUID> teamIds = memberships.stream()
				.map(member -> member.getId().getTeamId())
				.toList();
		Map<UUID, Long> memberCounts = memberService.countByTeams(teamIds);
		Map<UUID, Long> capacities = positionService.sumCapacityByTeams(teamIds);
		return PageResponse.from(memberships.map(member -> TeamMembershipResponse.from(
				member,
				memberCounts.getOrDefault(member.getId().getTeamId(), 0L),
				capacities.getOrDefault(member.getId().getTeamId(), 0L)
		)));
	}

	@Transactional
	public TeamResponse updateForUser(UUID userId, UUID teamId, UpdateTeamRequest request) {
		Team team = accessService.requireOwnedForUpdate(userId, teamId);
		accessService.ensureActive(team);
		Profile owner = team.getOwnerProfile();
		if (owner.getStatus() != ProfileStatus.ACTIVE) {
			throw new TeamProfileNotActiveException(owner.getId());
		}
		team.setName(request.name().strip());
		team.setPurpose(request.purpose().strip());
		team.setDescription(normalizeDescription(request.description()));
		teamRepository.flush();
		return toResponse(team, memberVisibilityService.filter(
				memberRepository.findByTeamIdOrderByJoinedAtAscProfileIdAsc(teamId),
				owner.getId()
		));
	}

	@Transactional
	public void leaveForUser(UUID userId, UUID teamId) {
		UUID ownerId = ownerProfileId(teamId);
		UUID profileId = profileService.findIdByUserId(userId);
		lockService.lock(List.of(ownerId, profileId), userId);
		Team team = teamRepository.findByIdForUpdate(teamId)
				.orElseThrow(() -> new TeamNotFoundException(teamId));
		accountAccessService.ensureAccessAllowed(userId);
		accessService.ensureActive(team);
		ensureNotOwner(team, profileId);
		if (removeMembership(teamId, profileId)) {
			invitationService.cancelPending(teamId, profileId);
		}
	}

	@Transactional
	public void removeMemberForUser(UUID userId, UUID teamId, UUID profileId) {
		Team team = accessService.requireOwnedForUpdate(userId, teamId, List.of(profileId));
		accessService.ensureActive(team);
		ensureNotOwner(team, profileId);
		removeMembership(teamId, profileId);
		invitationService.cancelPending(teamId, profileId);
	}

	@Transactional
	public void archiveForUser(UUID userId, UUID teamId) {
		Team team = accessService.requireOwnedForUpdate(userId, teamId);
		if (team.getStatus() == TeamStatus.ARCHIVED) {
			return;
		}
		team.setStatus(TeamStatus.ARCHIVED);
		invitationService.cancelPending(teamId, null);
	}

	private UUID ownerProfileId(UUID teamId) {
		return teamRepository.findOwnerProfileId(teamId)
				.orElseThrow(() -> new TeamNotFoundException(teamId));
	}

	private void ensureNotOwner(Team team, UUID profileId) {
		if (team.isOwnedBy(profileId)) {
			throw new TeamOwnerCannotLeaveException();
		}
	}

	private boolean removeMembership(UUID teamId, UUID profileId) {
		TeamMember member = memberRepository.findById(new TeamMemberId(teamId, profileId))
				.orElse(null);
		if (member == null) {
			return false;
		}
		memberRepository.delete(member);
		return true;
	}

	private TeamResponse toResponse(Team team, List<TeamMember> members) {
		Map<UUID, List<ProfilePhotoResponse>> photosByProfileId =
				photoService.findReadyPhotosByProfileIds(
						members.stream().map(member -> member.getProfile().getId()).toList()
				);
		return TeamResponse.from(team, members.stream()
				.map(member -> TeamMemberResponse.from(member, photosByProfileId.getOrDefault(
						member.getProfile().getId(), List.of()
				)))
				.toList(), positionService.findResponsesByTeam(team.getId()));
	}

	private String normalizeDescription(String description) {
		return description == null || description.isBlank() ? null : description.strip();
	}
}
