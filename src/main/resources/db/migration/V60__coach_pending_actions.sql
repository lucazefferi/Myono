-- A model proposal is not an authorization. The exact, server-validated operation waits here
-- until the athlete confirms it in the same conversation.
ALTER TABLE chat_conversations
    ADD COLUMN pending_action_type VARCHAR(40),
    ADD COLUMN pending_action_payload TEXT,
    ADD COLUMN pending_action_summary TEXT,
    ADD COLUMN pending_action_created_at TIMESTAMPTZ;

ALTER TABLE chat_conversations
    ADD CONSTRAINT ck_chat_pending_action_complete CHECK (
        (
            pending_action_type IS NULL
            AND pending_action_payload IS NULL
            AND pending_action_summary IS NULL
            AND pending_action_created_at IS NULL
        )
        OR
        (
            pending_action_type IS NOT NULL
            AND pending_action_payload IS NOT NULL
            AND pending_action_summary IS NOT NULL
            AND pending_action_created_at IS NOT NULL
        )
    );
