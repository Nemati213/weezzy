package ru.itmo.nemat.weezzy.notification.push;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface PushDeviceRepository extends JpaRepository<PushDevice, UUID> {
	@Modifying
	@Query(value = """
			INSERT INTO push_devices (id, user_id, token, platform, created_at, updated_at)
			VALUES (:id, :userId, :token, :platform, :now, :now)
			ON CONFLICT (token) DO UPDATE
			SET user_id = EXCLUDED.user_id,
				platform = EXCLUDED.platform,
				created_at = CASE
					WHEN push_devices.user_id = EXCLUDED.user_id THEN push_devices.created_at
					ELSE EXCLUDED.created_at
				END,
				updated_at = EXCLUDED.updated_at
			""", nativeQuery = true)
	void upsert(
			@Param("id") UUID id,
			@Param("userId") UUID userId,
			@Param("token") String token,
			@Param("platform") String platform,
			@Param("now") LocalDateTime now
	);

	@Modifying
	@Query(value = """
			DELETE FROM push_devices
			WHERE user_id = :userId
				AND id NOT IN (
					SELECT kept.id
					FROM push_devices kept
					WHERE kept.user_id = :userId
					ORDER BY kept.updated_at DESC, kept.id DESC
					LIMIT :limit
				)
			""", nativeQuery = true)
	int deleteOldest(@Param("userId") UUID userId, @Param("limit") int limit);

	@Modifying
	@Query("""
			DELETE FROM PushDevice device
			WHERE device.userId = :userId AND device.token = :token
			""")
	int deleteByUserIdAndToken(@Param("userId") UUID userId, @Param("token") String token);

	@Modifying
	@Query("DELETE FROM PushDevice device WHERE device.userId = :userId")
	int deleteAllByUserId(@Param("userId") UUID userId);

	@Modifying
	@Query("DELETE FROM PushDevice device WHERE device.token = :token")
	int deleteByToken(@Param("token") String token);

	List<PushDevice> findAllByUserIdOrderByUpdatedAtDescIdDesc(UUID userId);
}
