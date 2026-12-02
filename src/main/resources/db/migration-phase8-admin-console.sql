USE gamified_learning;

ALTER TABLE badges
    ADD COLUMN coin_reward INT NOT NULL DEFAULT 0 AFTER xp_reward,
    ADD CONSTRAINT chk_badges_coins CHECK (coin_reward >= 0);

ALTER TABLE challenges
    ADD COLUMN reward_coins INT NOT NULL DEFAULT 0 AFTER reward_xp,
    ADD COLUMN period_type VARCHAR(16) NOT NULL DEFAULT 'ONE_TIME' AFTER reward_coins,
    ADD CONSTRAINT chk_challenges_coins CHECK (reward_coins >= 0),
    ADD CONSTRAINT chk_challenges_period
        CHECK (period_type IN ('DAILY', 'WEEKLY', 'MONTHLY', 'ONE_TIME'));

CREATE TABLE learning_content_references (
    id BIGINT NOT NULL AUTO_INCREMENT,
    learning_content_id BIGINT NOT NULL,
    uploaded_by BIGINT NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(128) NOT NULL,
    file_data MEDIUMBLOB NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_content_references_content
        FOREIGN KEY (learning_content_id) REFERENCES learning_contents (id) ON DELETE CASCADE,
    CONSTRAINT fk_content_references_uploader
        FOREIGN KEY (uploaded_by) REFERENCES users (id) ON DELETE RESTRICT,
    INDEX idx_content_references_content (learning_content_id)
) ENGINE=InnoDB;
