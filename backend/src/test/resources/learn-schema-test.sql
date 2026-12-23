CREATE TABLE IF NOT EXISTS learn_progress (
    user_id BIGINT NOT NULL,
    lesson_id VARCHAR(100) NOT NULL,
    position INTEGER NOT NULL,
    completed BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP,
    PRIMARY KEY (user_id, lesson_id)
);

CREATE TABLE IF NOT EXISTS learn_quiz_attempt (
    user_id BIGINT NOT NULL,
    attempt_id UUID NOT NULL,
    lesson_id VARCHAR(100) NOT NULL,
    score INTEGER NOT NULL,
    question_count INTEGER NOT NULL,
    submitted_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, attempt_id)
);
