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

	@Test
	void bindsAgreedCleanupDefaultsAndOverrides() {
		runner.run(context -> {
			var properties = context.getBean(RecommendationProperties.class);
			assertThat(properties.impressionRetention()).isEqualTo(Duration.ofDays(7));
			assertThat(properties.cleanup()).isEqualTo(new RecommendationProperties.Cleanup(
					true, Duration.ofMinutes(15), 5000, 20));
		});
		runner.withPropertyValues(
				"app.recommendation.impression-retention=10d",
				"app.recommendation.cleanup.enabled=false",
				"app.recommendation.cleanup.interval=1m",
				"app.recommendation.cleanup.batch-size=100",
				"app.recommendation.cleanup.max-batches-per-run=2"
		).run(context -> {
			var properties = context.getBean(RecommendationProperties.class);
			assertThat(properties.impressionRetention()).isEqualTo(Duration.ofDays(10));
			assertThat(properties.cleanup()).isEqualTo(new RecommendationProperties.Cleanup(
					false, Duration.ofMinutes(1), 100, 2));
		});
	}

	@ParameterizedTest
	@ValueSource(strings = {"session.ttl=0s", "session.ttl=-1h",
			"session.max-active-per-profile=0", "session.max-entries=0",
			"impression-retention=0s", "impression-retention=6d", "impression-cooldown=8d",
			"cleanup.interval=0s", "cleanup.interval=-1m", "cleanup.batch-size=0",
			"cleanup.max-batches-per-run=0"})
	void rejectsInvalidSettings(String property) {
		runner.withPropertyValues("app.recommendation." + property)
				.run(context -> assertThat(context).hasFailed());
	}
}
