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
		@NotNull @DefaultValue("7d") Duration impressionRetention,
		@Valid @NotNull @DefaultValue Session session,
		@Valid @NotNull @DefaultValue Cleanup cleanup
) {
	@AssertTrue(message = "impression retention must be positive and cover cooldown")
	public boolean isRetentionSufficient() {
		return positive(impressionRetention) && impressionCooldown != null
				&& impressionRetention.compareTo(impressionCooldown) >= 0;
	}

	private static boolean positive(Duration duration) {
		return duration != null && !duration.isZero() && !duration.isNegative();
	}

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
			return positive(ttl);
		}
	}

	public record Cleanup(
			@DefaultValue("true") boolean enabled,
			@NotNull @DefaultValue("15m") Duration interval,
			@Positive @DefaultValue("5000") int batchSize,
			@Positive @DefaultValue("20") int maxBatchesPerRun
	) {
		@AssertTrue(message = "recommendation cleanup interval must be positive")
		public boolean isIntervalPositive() {
			return positive(interval);
		}
	}
}
