USE gamified_learning;

ALTER TABLE learning_contents
    ADD COLUMN interactive_data_json JSON NULL;

ALTER TABLE quizzes
    ADD COLUMN time_limit_seconds INT NOT NULL DEFAULT 600,
    ADD CONSTRAINT chk_quizzes_time_limit CHECK (time_limit_seconds > 0);

ALTER TABLE questions
    ADD COLUMN explanation TEXT NULL,
    ADD CONSTRAINT chk_questions_type
        CHECK (question_type IN ('MULTIPLE_CHOICE', 'TRUE_FALSE', 'SHORT_ANSWER'));

ALTER TABLE quiz_attempts
    ADD COLUMN time_taken_seconds INT NULL,
    ADD CONSTRAINT chk_attempts_time_taken
        CHECK (time_taken_seconds IS NULL OR time_taken_seconds >= 0);

CREATE TABLE quiz_attempt_answers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    attempt_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    submitted_answer TEXT NULL,
    is_correct BOOLEAN NOT NULL,
    awarded_points DECIMAL(7,2) NOT NULL DEFAULT 0.00,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_attempt_answers_question UNIQUE (attempt_id, question_id),
    CONSTRAINT fk_attempt_answers_attempt FOREIGN KEY (attempt_id) REFERENCES quiz_attempts (id) ON DELETE CASCADE,
    CONSTRAINT fk_attempt_answers_question FOREIGN KEY (question_id) REFERENCES questions (id) ON DELETE CASCADE
) ENGINE=InnoDB;
