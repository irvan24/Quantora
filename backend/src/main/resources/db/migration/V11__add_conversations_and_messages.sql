CREATE TABLE conversations (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title VARCHAR(160) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_conversations_title CHECK (title ~ '[^[:space:]]')
);

CREATE INDEX idx_conversations_user_activity ON conversations (user_id, updated_at DESC, id DESC);

CREATE TABLE conversation_messages (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    role VARCHAR(9) NOT NULL,
    content TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    sequence_number BIGINT NOT NULL,
    client_message_id UUID,
    CONSTRAINT ck_conversation_messages_role CHECK (role IN ('USER', 'ASSISTANT')),
    CONSTRAINT ck_conversation_messages_content CHECK (content ~ '[^[:space:]]'),
    CONSTRAINT ck_conversation_messages_sequence CHECK (sequence_number > 0),
    CONSTRAINT ck_conversation_messages_client_role CHECK (client_message_id IS NULL OR role = 'USER'),
    CONSTRAINT uk_conversation_messages_sequence UNIQUE (conversation_id, sequence_number),
    CONSTRAINT uk_conversation_messages_client_id UNIQUE (conversation_id, client_message_id)
);
