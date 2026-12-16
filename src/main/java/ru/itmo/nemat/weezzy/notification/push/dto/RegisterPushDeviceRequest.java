package ru.itmo.nemat.weezzy.notification.push.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ru.itmo.nemat.weezzy.notification.push.PushPlatform;

public record RegisterPushDeviceRequest(
		@NotBlank @Size(max = 1024) String token,
		@NotNull PushPlatform platform
) {
}
