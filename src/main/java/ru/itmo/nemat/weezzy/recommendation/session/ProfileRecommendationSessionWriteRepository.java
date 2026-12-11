package ru.itmo.nemat.weezzy.recommendation.session;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ProfileRecommendationSessionWriteRepository {
	private static final int BATCH_SIZE = 500;

	private final JdbcTemplate jdbc;

	public boolean serializeOwner(UUID ownerProfileId) {
		// A new tuple version makes waiting REPEATABLE_READ creators retry their snapshot.
		return jdbc.update("""
				UPDATE profiles SET id = id WHERE id = ? AND status <> 'DELETED'
				""", ownerProfileId) == 1;
	}

	public void insertEntries(UUID sessionId, List<UUID> targetProfileIds) {
		for (int start = 0; start < targetProfileIds.size(); start += BATCH_SIZE) {
			int offset = start;
			List<UUID> batch = targetProfileIds.subList(
					start,
					Math.min(start + BATCH_SIZE, targetProfileIds.size())
			);
			jdbc.batchUpdate("""
					INSERT INTO profile_recommendation_entries
					    (id, session_id, ordinal, target_profile_id)
					VALUES (?, ?, ?, ?)
					""", new BatchPreparedStatementSetter() {
				@Override
				public void setValues(PreparedStatement statement, int index)
						throws SQLException {
					statement.setObject(1, UUID.randomUUID());
					statement.setObject(2, sessionId);
					statement.setInt(3, offset + index);
					statement.setObject(4, batch.get(index));
				}

				@Override
				public int getBatchSize() {
					return batch.size();
				}
			});
		}
	}
}
