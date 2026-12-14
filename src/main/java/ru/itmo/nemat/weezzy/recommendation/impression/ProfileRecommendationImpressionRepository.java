package ru.itmo.nemat.weezzy.recommendation.impression;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ProfileRecommendationImpressionRepository
		extends JpaRepository<ProfileRecommendationImpression, ProfileRecommendationImpressionId> {
	void deleteAllBySourceProfileIdOrTargetProfileId(
			UUID sourceProfileId,
			UUID targetProfileId
	);
}
