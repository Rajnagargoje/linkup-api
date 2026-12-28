-- LinkUp P0 upgrade: guest 18+ attestation + moderation audit log.
-- Apply before/with the backend release when DDL_AUTO is not update.
-- Existing guest sessions default to false and must start again with an
-- explicit ageConfirmed18Plus=true attestation; they cannot enter random chat.

ALTER TABLE guest_sessions
    ADD COLUMN IF NOT EXISTS age_confirmed_18_plus boolean NOT NULL DEFAULT false;

CREATE TABLE IF NOT EXISTS moderation_actions (
    id BIGSERIAL PRIMARY KEY,
    admin_username VARCHAR(20) NOT NULL,
    target_public_id VARCHAR(64),
    action VARCHAR(24) NOT NULL,
    reason VARCHAR(500),
    report_id BIGINT,
    expires_at TIMESTAMP,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_moderation_actions_target
    ON moderation_actions (target_public_id, created_at DESC);
