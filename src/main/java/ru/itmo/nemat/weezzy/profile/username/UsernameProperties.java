package ru.itmo.nemat.weezzy.profile.username;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "app.profile.username")
public record UsernameProperties(
		@NotNull @DefaultValue("30d") Duration changeCooldown
) {
	@AssertTrue(message = "username change cooldown must be positive")
	public boolean isChangeCooldownPositive() {
		return changeCooldown != null
				&& !changeCooldown.isZero() && !changeCooldown.isNegative();
	}
}
