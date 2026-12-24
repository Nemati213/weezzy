package ru.itmo.nemat.weezzy.team.application.dto;

import ru.itmo.nemat.weezzy.team.application.TeamApplication;
import ru.itmo.nemat.weezzy.team.application.TeamApplicationStatus;

import java.time.LocalDateTime;
import java.util.UUID;

public record TeamApplicationResponse(
		UUID id,
		UUID teamId,
		String teamName,
		UUID requestId,
		UUID positionId,
		UUID teamPositionId,
		String positionName,
		UUID applicantProfileId,
		String message,
		TeamApplicationStatus status,
		LocalDateTime createdAt,
		LocalDateTime resolvedAt
) {
	public static TeamApplicationResponse from(TeamApplication application) {
		var position = application.getPosition();
		var team = position.getRequest().getTeam();
		return new TeamApplicationResponse(
				application.getId(), team.getId(), team.getName(),
				position.getRequest().getId(), position.getId(),
				position.getPosition().getId(), position.getPosition().getName(),
				application.getApplicantProfile().getId(), application.getMessage(),
				application.getStatus(), application.getCreatedAt(), application.getResolvedAt()
		);
	}
}
