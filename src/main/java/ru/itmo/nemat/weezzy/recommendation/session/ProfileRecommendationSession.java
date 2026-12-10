package ru.itmo.nemat.weezzy.recommendation.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ru.itmo.nemat.weezzy.recommendation.dto.RecommendationFilter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "profile_recommendation_sessions")
@Getter
@Setter
public class ProfileRecommendationSession {
	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false, updatable = false)
	private UUID ownerProfileId;

	@Column(nullable = false, updatable = false)
	private UUID clientRequestId;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false, updatable = false, columnDefinition = "jsonb")
	private RecommendationFilter filter;

	@Column(nullable = false, updatable = false)
	private int pageSize;

	@Column(nullable = false, updatable = false)
	private int entryCount;

	@Column(nullable = false, updatable = false)
	private boolean snapshotLimited;

	@Column(nullable = false, updatable = false)
	private LocalDateTime createdAt;

	@Column(nullable = false, updatable = false)
	private LocalDateTime expiresAt;
}
