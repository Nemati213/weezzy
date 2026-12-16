package ru.itmo.nemat.weezzy.notification.push.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UnregisterPushDeviceRequest(@NotBlank @Size(max = 1024) String token) {
}
