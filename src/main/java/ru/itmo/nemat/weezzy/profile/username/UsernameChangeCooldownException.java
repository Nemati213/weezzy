package ru.itmo.nemat.weezzy.profile.username;

import ru.itmo.nemat.weezzy.common.exception.ConflictException;

import java.time.LocalDateTime;

public class UsernameChangeCooldownException extends ConflictException {
	public UsernameChangeCooldownException(LocalDateTime availableAt) {
		super("Username can be changed again at: " + availableAt);
	}
}
