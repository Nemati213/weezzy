package ru.itmo.nemat.weezzy.recommendation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class RecommendationPropertiesTests {
	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withInitializer(context -> context.getEnvironment().getPropertySources()
					.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME))
			.withUserConfiguration(RecommendationConfiguration.class)
			.withPropertyValues(
					"app.recommendation.weights.skill=3",
					"app.recommendation.weights.interest=2",
					"app.recommendation.weights.goal=5",
					"app.recommendation.impression-cooldown=7d"
			);

	@Test
	void bindsAgreedSessionDefaults() {
		runner.run(context -> {
			assertThat(context).hasNotFailed();
			var session = context.getBean(RecommendationProperties.class).session();
			assertThat(session.ttl()).isEqualTo(Duration.ofHours(24));
			assertThat(session.maxActivePerProfile()).isEqualTo(10);
			assertThat(session.maxEntries()).isEqualTo(1000);
		});
	}

	@ParameterizedTest
	@ValueSource(strings = {"session.ttl=0s", "session.ttl=-1h",
			"session.max-active-per-profile=0", "session.max-entries=0"})
	void rejectsInvalidSessionSettings(String property) {
		runner.withPropertyValues("app.recommendation." + property)
				.run(context -> assertThat(context).hasFailed());
	}
}
