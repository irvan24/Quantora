CREATE TABLE conversation_submissions (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    conversation_id UUID NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    client_message_id UUID NOT NULL,
    user_message_id UUID NOT NULL REFERENCES conversation_messages (id) ON DELETE CASCADE,
    assistant_message_id UUID REFERENCES conversation_messages (id),
    started_conversation BOOLEAN NOT NULL,
    status VARCHAR(9) NOT NULL,
    attempt_id UUID,
    lease_until TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uk_conversation_submissions_client UNIQUE (user_id, client_message_id),
    CONSTRAINT ck_conversation_submissions_state CHECK (
        (status = 'RUNNING' AND attempt_id IS NOT NULL AND lease_until IS NOT NULL AND assistant_message_id IS NULL)
        OR (status = 'FAILED' AND attempt_id IS NULL AND lease_until IS NULL AND assistant_message_id IS NULL)
        OR (status = 'COMPLETED' AND attempt_id IS NULL AND lease_until IS NULL AND assistant_message_id IS NOT NULL)
    )
);

CREATE UNIQUE INDEX uk_conversation_submissions_running
    ON conversation_submissions (conversation_id) WHERE status = 'RUNNING';
CREATE INDEX idx_conversation_submissions_conversation ON conversation_submissions (conversation_id);
