package ru.itmo.nemat.weezzy.connection.vote.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import ru.itmo.nemat.weezzy.connection.vote.ProfileVote;
import ru.itmo.nemat.weezzy.connection.vote.ProfileVoteAction;

import java.time.LocalDateTime;
import java.util.UUID;

public record VoteResponse(
		UUID sourceProfileId,
		UUID targetProfileId,
		ProfileVoteAction action,
		LocalDateTime createdAt,
		LocalDateTime updatedAt,
		boolean targetDeleted,
		@JsonInclude(JsonInclude.Include.NON_NULL)
		Boolean matched
) {
	public static VoteResponse withMatch(ProfileVote profileVote, boolean matched) {
		return from(profileVote, false, matched);
	}

	public static VoteResponse from(ProfileVote profileVote, boolean targetDeleted) {
		return from(profileVote, targetDeleted, null);
	}

	private static VoteResponse from(
			ProfileVote profileVote,
			boolean targetDeleted,
			Boolean matched
	) {
		return new VoteResponse(
				profileVote.getSourceProfileId(),
				profileVote.getTargetProfileId(),
				profileVote.getAction(),
				profileVote.getCreatedAt(),
				profileVote.getUpdatedAt(),
				targetDeleted,
				matched
		);
	}
}
