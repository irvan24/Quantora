CREATE TABLE learn_progress (
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    lesson_id VARCHAR(100) NOT NULL,
    position INTEGER NOT NULL CHECK (position BETWEEN 0 AND 100),
    completed BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, lesson_id)
);
