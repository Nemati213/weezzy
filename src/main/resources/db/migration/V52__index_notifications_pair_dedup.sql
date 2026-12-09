CREATE INDEX idx_notifications_pair_dedup
    ON notifications (
        recipient_user_id,
        type,
        (COALESCE(payload ->> 'sourceProfileId', payload ->> 'matchedProfileId')),
        created_at DESC
    )
    WHERE type IN ('NEW_LIKE', 'NEW_MATCH');
