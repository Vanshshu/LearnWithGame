USE gamified_learning;

ALTER TABLE profiles
    ADD COLUMN coins INT NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_profiles_coins CHECK (coins >= 0);

ALTER TABLE topics
    ADD COLUMN difficulty VARCHAR(16) NOT NULL DEFAULT 'BEGINNER',
    ADD COLUMN prerequisite_topic_id BIGINT NULL,
    ADD COLUMN estimated_learning_time_minutes INT NOT NULL DEFAULT 15,
    ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED',
    ADD CONSTRAINT fk_topics_prerequisite
        FOREIGN KEY (prerequisite_topic_id) REFERENCES topics (id) ON DELETE SET NULL,
    ADD CONSTRAINT chk_topics_difficulty CHECK (difficulty IN ('BEGINNER', 'INTERMEDIATE', 'ADVANCED')),
    ADD CONSTRAINT chk_topics_estimated_time CHECK (estimated_learning_time_minutes > 0),
    ADD CONSTRAINT chk_topics_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED'));

ALTER TABLE learning_objectives
    ADD COLUMN difficulty VARCHAR(16) NOT NULL DEFAULT 'BEGINNER',
    ADD COLUMN prerequisite_objective_id BIGINT NULL,
    ADD COLUMN estimated_learning_time_minutes INT NOT NULL DEFAULT 15,
    ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED',
    ADD CONSTRAINT fk_objectives_prerequisite
        FOREIGN KEY (prerequisite_objective_id) REFERENCES learning_objectives (id) ON DELETE SET NULL,
    ADD CONSTRAINT chk_objectives_difficulty CHECK (difficulty IN ('BEGINNER', 'INTERMEDIATE', 'ADVANCED')),
    ADD CONSTRAINT chk_objectives_estimated_time CHECK (estimated_learning_time_minutes > 0),
    ADD CONSTRAINT chk_objectives_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED'));
