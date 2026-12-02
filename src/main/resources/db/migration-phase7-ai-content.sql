USE gamified_learning;

CREATE TABLE ai_content_reviews (
    id BIGINT NOT NULL AUTO_INCREMENT,
    objective_id BIGINT NOT NULL,
    content_kind VARCHAR(16) NOT NULL,
    title VARCHAR(180) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    generated_by BIGINT NOT NULL,
    reviewed_by BIGINT NULL,
    review_note TEXT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    reviewed_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_ai_review_kind CHECK (content_kind IN ('LESSON', 'QUIZ')),
    CONSTRAINT chk_ai_review_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT fk_ai_review_objective FOREIGN KEY (objective_id) REFERENCES learning_objectives (id) ON DELETE CASCADE,
    CONSTRAINT fk_ai_review_generator FOREIGN KEY (generated_by) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_ai_review_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id) ON DELETE SET NULL,
    INDEX idx_ai_reviews_status_created (status, created_at)
) ENGINE=InnoDB;

ALTER TABLE learning_contents
    ADD COLUMN ai_review_id BIGINT NULL,
    ADD CONSTRAINT fk_contents_ai_review
        FOREIGN KEY (ai_review_id) REFERENCES ai_content_reviews (id) ON DELETE SET NULL;

ALTER TABLE quizzes
    ADD COLUMN ai_review_id BIGINT NULL,
    ADD CONSTRAINT fk_quizzes_ai_review
        FOREIGN KEY (ai_review_id) REFERENCES ai_content_reviews (id) ON DELETE SET NULL;

ALTER TABLE ai_interactions
    ADD COLUMN subject_id BIGINT NULL,
    ADD COLUMN topic_id BIGINT NULL,
    ADD COLUMN learning_objective_id BIGINT NULL,
    ADD COLUMN result_status VARCHAR(16) NOT NULL DEFAULT 'SUCCESS',
    ADD CONSTRAINT chk_ai_interaction_status CHECK (result_status IN ('SUCCESS', 'FALLBACK')),
    ADD CONSTRAINT fk_ai_interactions_subject
        FOREIGN KEY (subject_id) REFERENCES subjects (id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_ai_interactions_topic
        FOREIGN KEY (topic_id) REFERENCES topics (id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_ai_interactions_objective
        FOREIGN KEY (learning_objective_id) REFERENCES learning_objectives (id) ON DELETE SET NULL;
