package ru.itmo.nemat.weezzy.notification.push;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.itmo.nemat.weezzy.notification.push.dto.RegisterPushDeviceRequest;
import ru.itmo.nemat.weezzy.notification.push.dto.UnregisterPushDeviceRequest;
import ru.itmo.nemat.weezzy.security.JwtAuthenticatedUser;

@RestController
@RequestMapping("/api/devices/me")
@RequiredArgsConstructor
public class PushDeviceController {
	private final PushDeviceService deviceService;

	@PostMapping
	public ResponseEntity<Void> register(
			@AuthenticationPrincipal JwtAuthenticatedUser authenticatedUser,
			@Valid @RequestBody RegisterPushDeviceRequest request
	) {
		deviceService.register(authenticatedUser.id(), request);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping
	public ResponseEntity<Void> unregister(
			@AuthenticationPrincipal JwtAuthenticatedUser authenticatedUser,
			@Valid @RequestBody UnregisterPushDeviceRequest request
	) {
		deviceService.unregister(authenticatedUser.id(), request.token());
		return ResponseEntity.noContent().build();
	}
}
