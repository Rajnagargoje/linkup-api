-- Run once on Neon/PostgreSQL (safe to re-run). Hibernate ddl-auto=update
-- may create some of these; IF NOT EXISTS keeps this idempotent.
CREATE INDEX IF NOT EXISTS idx_users_discovery ON users (location_visible, is_active, is_banned, is_deleted, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_users_lat_lng ON users (latitude, longitude);
CREATE INDEX IF NOT EXISTS idx_users_geohash ON users (geohash);
CREATE INDEX IF NOT EXISTS idx_users_online_updated ON users (online, updated_at DESC);
CREATE INDEX IF NOT EXISTS idx_connections_sender_status_created ON connections (sender_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_connections_receiver_status_created ON connections (receiver_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_participant_user ON conversation_participants (user_id);
CREATE INDEX IF NOT EXISTS idx_participant_conversation ON conversation_participants (conversation_id);
CREATE INDEX IF NOT EXISTS idx_messages_conversation_id ON messages (conversation_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_messages_sender_conversation ON messages (sender_id, conversation_id);
CREATE INDEX IF NOT EXISTS idx_notifications_inbox ON app_notifications (recipient, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_notifications_unread ON app_notifications (recipient, read_at, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_notifications_reference ON app_notifications (recipient, type, reference_id);
CREATE INDEX IF NOT EXISTS idx_notifications_push ON app_notifications (push_done, next_attempt_at);
CREATE INDEX IF NOT EXISTS idx_chat_blocks_target_blocker ON chat_blocks (target, blocker);
CREATE INDEX IF NOT EXISTS idx_chat_reports_reporter_target ON chat_reports (reporter, target);
CREATE INDEX IF NOT EXISTS idx_email_codes_lookup ON email_verification_codes (username, purpose, consumed, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_message_attachments_message ON message_attachments (message_id);
CREATE INDEX IF NOT EXISTS idx_message_reactions_message ON message_reactions (message_id);
