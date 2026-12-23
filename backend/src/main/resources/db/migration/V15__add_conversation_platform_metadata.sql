ALTER TABLE conversation_messages ADD COLUMN platform_resources VARCHAR(320);
ALTER TABLE conversation_submissions ADD COLUMN platform_context_fingerprint VARCHAR(64);
