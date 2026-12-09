package ru.itmo.nemat.weezzy.notification;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "app.notification")
public record NotificationProperties(
		@NotNull @DefaultValue("15d") Duration pairDedupWindow
) {
	@AssertTrue(message = "notification pair dedup window must be positive")
	public boolean isPairDedupWindowPositive() {
		return pairDedupWindow != null
				&& !pairDedupWindow.isZero()
				&& !pairDedupWindow.isNegative();
	}
}
