CREATE TABLE push_devices (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token VARCHAR(1024) NOT NULL,
    platform VARCHAR(20) NOT NULL,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    CONSTRAINT uq_push_devices_token UNIQUE (token),
    CONSTRAINT push_devices_platform_check CHECK (platform IN ('ANDROID', 'IOS'))
);

CREATE INDEX idx_push_devices_user_updated
ON push_devices (user_id, updated_at DESC, id DESC);

ALTER TABLE outbox_events DROP CONSTRAINT outbox_events_type_check;
ALTER TABLE outbox_events ADD CONSTRAINT outbox_events_type_check
    CHECK (event_type IN (
        'PROFILE_LIKED', 'MATCH_CREATED', 'REPORT_DECIDED',
        'ACCOUNT_SANCTION_CREATED', 'ACCOUNT_SANCTION_REVOKED',
        'LUNCH_GROUP_FORMED', 'LUNCH_EXTENSION_REQUESTED', 'LUNCH_GROUP_CANCELLED',
        'TEAM_INVITATION_SENT', 'TEAM_INVITATION_RESOLVED',
        'TEAM_APPLICATION_CHANGED', 'NOTIFICATION_CREATED'
    ));
