package ru.itmo.nemat.weezzy.recommendation.cleanup;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.recommendation.cleanup.enabled",
		havingValue = "true", matchIfMissing = true)
public class ProfileRecommendationCleanupScheduler {
	private final ProfileRecommendationCleanupService service;

	@Scheduled(fixedDelayString = "${app.recommendation.cleanup.interval:PT15M}")
	public void cleanup() {
		var result = service.cleanup();
		if (!result.isEmpty()) {
			log.info("Deleted people feed data: {} sessions, {} entries, {} impressions",
					result.sessions(), result.entries(), result.impressions());
		}
	}
}
