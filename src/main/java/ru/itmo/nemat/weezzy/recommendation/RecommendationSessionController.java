package ru.itmo.nemat.weezzy.recommendation;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.itmo.nemat.weezzy.profile.ProfileService;
import ru.itmo.nemat.weezzy.recommendation.dto.CreateRecommendationSessionRequest;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationSessionPageResponse;
import ru.itmo.nemat.weezzy.recommendation.dto.RecordRecommendationImpressionsRequest;
import ru.itmo.nemat.weezzy.recommendation.impression.ProfileRecommendationSessionImpressionService;
import ru.itmo.nemat.weezzy.recommendation.page.ProfileRecommendationPageService;
import ru.itmo.nemat.weezzy.recommendation.session.ProfileRecommendationSessionService;
import ru.itmo.nemat.weezzy.security.JwtAuthenticatedUser;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/recommendations/me/sessions")
@RequiredArgsConstructor
public class RecommendationSessionController {
	private final ProfileRecommendationSessionService sessions;
	private final ProfileRecommendationPageService pages;
	private final ProfileRecommendationSessionImpressionService impressions;
	private final ProfileService profileService;

	@PostMapping
	public ResponseEntity<RecommendationSessionPageResponse> create(
			@AuthenticationPrincipal JwtAuthenticatedUser user,
			@Valid @RequestBody CreateRecommendationSessionRequest request
	) {
		UUID profileId = profileService.findIdByUserId(user.id());
		var session = sessions.createForProfile(
				profileId,
				request.clientRequestId(),
				request.pageSize(),
				request.filter()
		);
		var page = pages.findForProfile(profileId, session.sessionId(), null);
		return ResponseEntity
				.status(session.created() ? HttpStatus.CREATED : HttpStatus.OK)
				.location(URI.create("/api/recommendations/me/sessions/"
						+ session.sessionId()))
				.cacheControl(CacheControl.noStore().cachePrivate())
				.body(page);
	}

	@GetMapping("/{sessionId}")
	public ResponseEntity<RecommendationSessionPageResponse> find(
			@AuthenticationPrincipal JwtAuthenticatedUser user,
			@PathVariable UUID sessionId,
			@RequestParam(required = false) String cursor
	) {
		UUID profileId = profileService.findIdByUserId(user.id());
		return ResponseEntity.ok()
				.cacheControl(CacheControl.noStore().cachePrivate())
				.body(pages.findForProfile(profileId, sessionId, cursor));
	}

	@PostMapping("/{sessionId}/impressions")
	public ResponseEntity<Void> recordImpressions(
			@AuthenticationPrincipal JwtAuthenticatedUser user,
			@PathVariable UUID sessionId,
			@Valid @RequestBody RecordRecommendationImpressionsRequest request
	) {
		UUID profileId = profileService.findIdByUserId(user.id());
		impressions.recordForProfile(profileId, sessionId, request.entryIds());
		return ResponseEntity.noContent()
				.cacheControl(CacheControl.noStore().cachePrivate())
				.build();
	}
}
