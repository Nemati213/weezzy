package ru.itmo.nemat.weezzy.profile.username;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class UsernamePropertiesTests {
	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(UsernameConfiguration.class);

	@Test
	void defaultsToThirtyDays() {
		runner.run(context -> assertThat(context.getBean(UsernameProperties.class)
				.changeCooldown()).isEqualTo(Duration.ofDays(30)));
	}

	@ParameterizedTest
	@ValueSource(strings = {"0s", "-1h"})
	void rejectsNonPositiveCooldown(String duration) {
		runner.withPropertyValues("app.profile.username.change-cooldown=" + duration)
				.run(context -> assertThat(context).hasFailed());
	}
}
