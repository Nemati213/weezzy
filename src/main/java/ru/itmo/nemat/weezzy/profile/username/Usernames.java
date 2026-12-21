package ru.itmo.nemat.weezzy.profile.username;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class Usernames {
	public static final String PATTERN = "^[A-Za-z0-9_]{3,20}$";
	public static final String MESSAGE =
			"must be 3-20 characters: latin letters, digits or underscore";

	private static final String GENERATED_PREFIX = "user_";
	private static final int GENERATED_SUFFIX_LENGTH = 12;
	private static final Set<String> RESERVED = Set.of(
			"admin", "admins", "administrator", "moderator", "moderators", "mod",
			"support", "help", "helpdesk", "system", "root", "superuser", "staff",
			"official", "security", "service", "bot", "weezzy", "itmo",
			"team", "api", "me", "null", "undefined", "anonymous", "deleted"
	);

	private Usernames() {
	}

	public static boolean isReserved(String username) {
		return RESERVED.contains(
				username.replace("_", "").toLowerCase(Locale.ROOT)
		);
	}

	public static String generate() {
		return GENERATED_PREFIX + UUID.randomUUID().toString()
				.replace("-", "")
				.substring(0, GENERATED_SUFFIX_LENGTH);
	}
}
