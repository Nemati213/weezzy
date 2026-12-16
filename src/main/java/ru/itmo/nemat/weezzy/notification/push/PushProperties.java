package ru.itmo.nemat.weezzy.notification.push;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "app.push")
public record PushProperties(
		@NotNull @DefaultValue("LOG") Provider provider,
		@NotNull @DefaultValue("1d") Duration ttl,
		@Min(1) @Max(50) @DefaultValue("10") int maxDevicesPerUser,
		@NotNull @Valid @DefaultValue Fcm fcm
) {
	public enum Provider {
		LOG,
		FCM
	}

	public record Fcm(
			String credentialsFile,
			String projectId,
			@NotBlank @DefaultValue("https://fcm.googleapis.com") String baseUrl,
			@NotNull @DefaultValue("5s") Duration connectTimeout,
			@NotNull @DefaultValue("10s") Duration readTimeout
	) {
	}

	@AssertTrue(message = "push ttl must be between 1 second and 28 days")
	public boolean isTtlValid() {
		return ttl != null
				&& ttl.compareTo(Duration.ofSeconds(1)) >= 0
				&& ttl.compareTo(Duration.ofDays(28)) <= 0;
	}

	@AssertTrue(message = "app.push.fcm.credentials-file is required for the FCM provider")
	public boolean isFcmConfigured() {
		return provider != Provider.FCM
				|| (fcm != null && fcm.credentialsFile() != null && !fcm.credentialsFile().isBlank());
	}
}
