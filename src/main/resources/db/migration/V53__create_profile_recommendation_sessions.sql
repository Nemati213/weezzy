CREATE TABLE profile_recommendation_sessions (
    id UUID PRIMARY KEY,
    owner_profile_id UUID NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    client_request_id UUID NOT NULL,
    filter JSONB NOT NULL,
    page_size INTEGER NOT NULL CHECK (page_size BETWEEN 1 AND 50),
    entry_count INTEGER NOT NULL CHECK (entry_count >= 0),
    snapshot_limited BOOLEAN NOT NULL,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    CONSTRAINT uq_profile_recommendation_session_request
        UNIQUE (owner_profile_id, client_request_id),
    CONSTRAINT profile_recommendation_session_lifetime CHECK (expires_at > created_at)
);

CREATE INDEX idx_profile_recommendation_sessions_owner_created
    ON profile_recommendation_sessions (owner_profile_id, created_at, id);
CREATE INDEX idx_profile_recommendation_sessions_expiry
    ON profile_recommendation_sessions (expires_at, id);

CREATE TABLE profile_recommendation_entries (
    id UUID PRIMARY KEY,
    session_id UUID NOT NULL
        REFERENCES profile_recommendation_sessions(id) ON DELETE CASCADE,
    ordinal INTEGER NOT NULL CHECK (ordinal >= 0),
    target_profile_id UUID REFERENCES profiles(id) ON DELETE SET NULL,
    first_delivered_at TIMESTAMP WITHOUT TIME ZONE,
    first_shown_at TIMESTAMP WITHOUT TIME ZONE,
    CONSTRAINT uq_profile_recommendation_entry_ordinal UNIQUE (session_id, ordinal),
    CONSTRAINT uq_profile_recommendation_entry_target UNIQUE (session_id, target_profile_id),
    CONSTRAINT profile_recommendation_entry_show_after_delivery
        CHECK (first_shown_at IS NULL OR
            (first_delivered_at IS NOT NULL AND first_shown_at >= first_delivered_at))
);

CREATE INDEX idx_profile_recommendation_entries_target
    ON profile_recommendation_entries (target_profile_id)
    WHERE target_profile_id IS NOT NULL;

CREATE INDEX idx_profile_recommendation_impressions_retention
    ON profile_recommendation_impressions (shown_at, source_profile_id, target_profile_id);
