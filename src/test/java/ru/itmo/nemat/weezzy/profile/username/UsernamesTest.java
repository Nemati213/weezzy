package ru.itmo.nemat.weezzy.profile.username;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class UsernamesTest {
	@ParameterizedTest
	@ValueSource(strings = {"admin", "ADMIN", "_admin_", "a_d_m_i_n", "Support", "weezzy"})
	void recognizesReservedNamesIgnoringCaseAndUnderscores(String username) {
		assertThat(Usernames.isReserved(username)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = {"nemat", "administrators_fan", "___"})
	void allowsOrdinaryNames(String username) {
		assertThat(Usernames.isReserved(username)).isFalse();
	}

	@Test
	void generatesDifferentValidNames() {
		String first = Usernames.generate();

		assertThat(first).matches(Usernames.PATTERN).startsWith("user_");
		assertThat(Usernames.generate()).isNotEqualTo(first);
	}
}
