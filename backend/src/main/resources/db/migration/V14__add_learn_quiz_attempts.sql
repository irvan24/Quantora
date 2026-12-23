ALTER TABLE learn_progress ADD COLUMN completed_at TIMESTAMPTZ;
UPDATE learn_progress SET completed_at = updated_at WHERE completed;

CREATE TABLE learn_quiz_attempt (
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    attempt_id UUID NOT NULL,
    lesson_id VARCHAR(100) NOT NULL,
    score INTEGER NOT NULL,
    question_count INTEGER NOT NULL CHECK (question_count BETWEEN 1 AND 100),
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, attempt_id),
    CHECK (score BETWEEN 0 AND question_count)
);
CREATE INDEX learn_quiz_attempt_lesson_idx ON learn_quiz_attempt (user_id, lesson_id, submitted_at DESC);
