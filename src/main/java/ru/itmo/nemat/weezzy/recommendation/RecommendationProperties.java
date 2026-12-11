package ru.itmo.nemat.weezzy.recommendation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "app.recommendation")
public record RecommendationProperties(
		@Valid @NotNull Weights weights,
		@NotNull Duration impressionCooldown,
		@Valid @NotNull @DefaultValue Session session
) {
	public record Weights(
			@PositiveOrZero int skill,
			@PositiveOrZero int interest,
			@PositiveOrZero int goal
	) {
	}

	public record Session(
			@NotNull @DefaultValue("24h") Duration ttl,
			@Positive @DefaultValue("10") int maxActivePerProfile,
			@Positive @DefaultValue("1000") int maxEntries
	) {
		@AssertTrue(message = "recommendation session ttl must be positive")
		public boolean isTtlPositive() {
			return ttl != null && !ttl.isZero() && !ttl.isNegative();
		}
	}
}
