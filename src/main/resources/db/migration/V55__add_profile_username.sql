ALTER TABLE profiles
    ADD COLUMN username varchar(20),
    ADD COLUMN username_changed_at timestamp;

UPDATE profiles
SET username = 'user_' || substr(replace(gen_random_uuid()::text, '-', ''), 1, 12)
WHERE status <> 'DELETED';

ALTER TABLE profiles
    ADD CONSTRAINT profiles_username_format_check
        CHECK (username ~ '^[A-Za-z0-9_]{3,20}$'),
    ADD CONSTRAINT profiles_username_required_check
        CHECK (status = 'DELETED' OR username IS NOT NULL);

CREATE UNIQUE INDEX uq_profiles_username ON profiles (LOWER(username));
