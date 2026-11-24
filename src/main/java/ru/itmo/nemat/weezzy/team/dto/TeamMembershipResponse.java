package ru.itmo.nemat.weezzy.team.dto;

import ru.itmo.nemat.weezzy.team.Team;
import ru.itmo.nemat.weezzy.team.TeamStatus;
import ru.itmo.nemat.weezzy.team.member.TeamMember;

import java.time.LocalDateTime;
import java.util.UUID;

public record TeamMembershipResponse(
		UUID teamId,
		String name,
		String purpose,
		TeamStatus status,
		UUID ownerProfileId,
		boolean owner,
		UUID positionId,
		String positionName,
		long memberCount,
		long remainingSlotsCount,
		LocalDateTime joinedAt,
		LocalDateTime updatedAt
) {
	public static TeamMembershipResponse from(
			TeamMember member, long memberCount, long capacity
	) {
		Team team = member.getTeam();
		UUID ownerProfileId = team.getOwnerProfile().getId();
		return new TeamMembershipResponse(
				team.getId(),
				team.getName(),
				team.getPurpose(),
				team.getStatus(),
				ownerProfileId,
				ownerProfileId.equals(member.getId().getProfileId()),
				member.getPosition().getId(),
				member.getPosition().getName(),
				memberCount,
				Math.max(capacity - memberCount, 0),
				member.getJoinedAt(),
				team.getUpdatedAt()
		);
	}
}
