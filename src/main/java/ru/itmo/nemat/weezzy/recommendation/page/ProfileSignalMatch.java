package ru.itmo.nemat.weezzy.recommendation.page;

import java.util.UUID;

public record ProfileSignalMatch(UUID profileId, Kind kind, String name) {
	public enum Kind {
		SKILL,
		INTEREST,
		GOAL
	}
}
