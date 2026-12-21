package ru.itmo.nemat.weezzy.profile.username;

import ru.itmo.nemat.weezzy.common.exception.ConflictException;

public class UsernameUnavailableException extends ConflictException {
	public UsernameUnavailableException(String username) {
		super("Username is not available: " + username);
	}
}
