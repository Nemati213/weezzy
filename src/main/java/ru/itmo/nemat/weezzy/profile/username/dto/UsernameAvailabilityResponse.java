package ru.itmo.nemat.weezzy.profile.username.dto;

public record UsernameAvailabilityResponse(
		String username,
		boolean available
) {
}
