CREATE DATABASE IF NOT EXISTS gamified_learning
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;
USE gamified_learning;

CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(80) NOT NULL,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(16) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_users_username UNIQUE (username),
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT chk_users_role CHECK (role IN ('STUDENT', 'ADMIN')),
    INDEX idx_users_role (role)
) ENGINE=InnoDB;

CREATE TABLE profiles (
    user_id BIGINT NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    preferred_language VARCHAR(32) NOT NULL DEFAULT 'en',
    coins INT NOT NULL DEFAULT 0,
    date_of_birth DATE NULL,
    school_name VARCHAR(160) NULL,
    avatar_url VARCHAR(2048) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_id),
    CONSTRAINT chk_profiles_coins CHECK (coins >= 0),
    CONSTRAINT fk_profiles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE subjects (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(120) NOT NULL,
    description TEXT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_subjects_name UNIQUE (name)
) ENGINE=InnoDB;

CREATE TABLE topics (
    id BIGINT NOT NULL AUTO_INCREMENT,
    subject_id BIGINT NOT NULL,
    title VARCHAR(180) NOT NULL,
    description TEXT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    difficulty VARCHAR(16) NOT NULL DEFAULT 'BEGINNER',
    prerequisite_topic_id BIGINT NULL,
    estimated_learning_time_minutes INT NOT NULL DEFAULT 15,
    status VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_topics_subject_title UNIQUE (subject_id, title),
    CONSTRAINT fk_topics_subject FOREIGN KEY (subject_id) REFERENCES subjects (id) ON DELETE CASCADE,
    CONSTRAINT fk_topics_prerequisite FOREIGN KEY (prerequisite_topic_id) REFERENCES topics (id) ON DELETE SET NULL,
    CONSTRAINT chk_topics_difficulty CHECK (difficulty IN ('BEGINNER', 'INTERMEDIATE', 'ADVANCED')),
    CONSTRAINT chk_topics_estimated_time CHECK (estimated_learning_time_minutes > 0),
    CONSTRAINT chk_topics_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    INDEX idx_topics_subject_order (subject_id, sort_order)
) ENGINE=InnoDB;

CREATE TABLE learning_objectives (
    id BIGINT NOT NULL AUTO_INCREMENT,
    topic_id BIGINT NOT NULL,
    code VARCHAR(80) NOT NULL,
    description TEXT NOT NULL,
    difficulty VARCHAR(16) NOT NULL DEFAULT 'BEGINNER',
    prerequisite_objective_id BIGINT NULL,
    estimated_learning_time_minutes INT NOT NULL DEFAULT 15,
    status VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED',
    mastery_threshold DECIMAL(5,2) NOT NULL DEFAULT 70.00,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_learning_objectives_code UNIQUE (code),
    CONSTRAINT fk_objectives_prerequisite FOREIGN KEY (prerequisite_objective_id) REFERENCES learning_objectives (id) ON DELETE SET NULL,
    CONSTRAINT chk_objectives_difficulty CHECK (difficulty IN ('BEGINNER', 'INTERMEDIATE', 'ADVANCED')),
    CONSTRAINT chk_objectives_estimated_time CHECK (estimated_learning_time_minutes > 0),
    CONSTRAINT chk_objectives_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    CONSTRAINT chk_objectives_threshold CHECK (mastery_threshold BETWEEN 0 AND 100),
    CONSTRAINT fk_objectives_topic FOREIGN KEY (topic_id) REFERENCES topics (id) ON DELETE CASCADE,
    INDEX idx_objectives_topic (topic_id)
) ENGINE=InnoDB;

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

CREATE TABLE learning_contents (
    id BIGINT NOT NULL AUTO_INCREMENT,
    learning_objective_id BIGINT NOT NULL,
    ai_review_id BIGINT NULL,
    title VARCHAR(180) NOT NULL,
    content_type VARCHAR(32) NOT NULL,
    body MEDIUMTEXT NULL,
    media_url VARCHAR(2048) NULL,
    interactive_data_json JSON NULL,
    sort_order INT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_contents_objective FOREIGN KEY (learning_objective_id) REFERENCES learning_objectives (id) ON DELETE CASCADE,
    CONSTRAINT fk_contents_ai_review FOREIGN KEY (ai_review_id) REFERENCES ai_content_reviews (id) ON DELETE SET NULL,
    INDEX idx_contents_objective_order (learning_objective_id, sort_order)
) ENGINE=InnoDB;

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

CREATE TABLE quizzes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    topic_id BIGINT NOT NULL,
    created_by BIGINT NULL,
    title VARCHAR(180) NOT NULL,
    description TEXT NULL,
    passing_score DECIMAL(5,2) NOT NULL DEFAULT 60.00,
    time_limit_seconds INT NOT NULL DEFAULT 600,
    is_published BOOLEAN NOT NULL DEFAULT FALSE,
    ai_review_id BIGINT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT chk_quizzes_passing_score CHECK (passing_score BETWEEN 0 AND 100),
    CONSTRAINT chk_quizzes_time_limit CHECK (time_limit_seconds > 0),
    CONSTRAINT fk_quizzes_topic FOREIGN KEY (topic_id) REFERENCES topics (id) ON DELETE CASCADE,
    CONSTRAINT fk_quizzes_creator FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_quizzes_ai_review FOREIGN KEY (ai_review_id) REFERENCES ai_content_reviews (id) ON DELETE SET NULL,
    INDEX idx_quizzes_topic_published (topic_id, is_published),
    INDEX idx_quizzes_creator (created_by)
) ENGINE=InnoDB;

CREATE TABLE questions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    quiz_id BIGINT NOT NULL,
    prompt TEXT NOT NULL,
    question_type VARCHAR(32) NOT NULL,
    options_json JSON NULL,
    correct_answer_json JSON NOT NULL,
    explanation TEXT NULL,
    category VARCHAR(100) NOT NULL DEFAULT 'General',
    points DECIMAL(7,2) NOT NULL DEFAULT 1.00,
    sort_order INT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT chk_questions_points CHECK (points > 0),
    CONSTRAINT chk_questions_type CHECK (question_type IN ('MULTIPLE_CHOICE', 'TRUE_FALSE', 'SHORT_ANSWER')),
    CONSTRAINT fk_questions_quiz FOREIGN KEY (quiz_id) REFERENCES quizzes (id) ON DELETE CASCADE,
    INDEX idx_questions_quiz_order (quiz_id, sort_order)
) ENGINE=InnoDB;

CREATE TABLE quiz_attempts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    quiz_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'IN_PROGRESS',
    score_percent DECIMAL(5,2) NULL,
    earned_points DECIMAL(9,2) NULL,
    total_points DECIMAL(9,2) NULL,
    time_taken_seconds INT NULL,
    recommendation_id BIGINT NULL,
    started_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    completed_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT chk_attempts_status CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'ABANDONED')),
    CONSTRAINT chk_attempts_score CHECK (score_percent IS NULL OR score_percent BETWEEN 0 AND 100),
    CONSTRAINT chk_attempts_time_taken CHECK (time_taken_seconds IS NULL OR time_taken_seconds >= 0),
    CONSTRAINT fk_attempts_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_attempts_quiz FOREIGN KEY (quiz_id) REFERENCES quizzes (id) ON DELETE CASCADE,
    INDEX idx_attempts_user_started (user_id, started_at),
    INDEX idx_attempts_quiz (quiz_id)
) ENGINE=InnoDB;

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

CREATE TABLE progress (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    learning_objective_id BIGINT NOT NULL,
    mastery_score DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    status VARCHAR(16) NOT NULL DEFAULT 'NOT_STARTED',
    last_accessed_at DATETIME(6) NULL,
    completed_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_progress_user_objective UNIQUE (user_id, learning_objective_id),
    CONSTRAINT chk_progress_score CHECK (mastery_score BETWEEN 0 AND 100),
    CONSTRAINT chk_progress_status CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED')),
    CONSTRAINT fk_progress_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_progress_objective FOREIGN KEY (learning_objective_id) REFERENCES learning_objectives (id) ON DELETE CASCADE,
    INDEX idx_progress_user_status (user_id, status)
) ENGINE=InnoDB;

CREATE TABLE badges (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(120) NOT NULL,
    description TEXT NOT NULL,
    icon_url VARCHAR(2048) NULL,
    xp_reward INT NOT NULL DEFAULT 0,
    coin_reward INT NOT NULL DEFAULT 0,
    criteria_json JSON NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_badges_name UNIQUE (name),
    CONSTRAINT chk_badges_xp CHECK (xp_reward >= 0),
    CONSTRAINT chk_badges_coins CHECK (coin_reward >= 0)
) ENGINE=InnoDB;

INSERT INTO badges (name, description, xp_reward, criteria_json) VALUES
    ('First Lesson', 'Complete your first learning objective.', 25, '{"completedObjectives":1}'),
    ('7 Day Streak', 'Learn on seven consecutive days.', 50, '{"consecutiveDays":7}'),
    ('Quiz Master', 'Complete ten different quizzes.', 50, '{"completedQuizzes":10}'),
    ('10 Lessons Completed', 'Complete ten learning objectives.', 50, '{"completedObjectives":10}'),
    ('Perfect Score', 'Earn a perfect score on a quiz.', 25, '{"scorePercent":100}'),
    ('Fast Learner', 'Score at least 90% on a quiz in two minutes or less.', 50,
        '{"scorePercentAtLeast":90,"timeLimitSeconds":120}');

CREATE TABLE achievements (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    badge_id BIGINT NOT NULL,
    earned_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    metadata_json JSON NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_achievements_user_badge UNIQUE (user_id, badge_id),
    CONSTRAINT fk_achievements_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_achievements_badge FOREIGN KEY (badge_id) REFERENCES badges (id) ON DELETE CASCADE,
    INDEX idx_achievements_badge (badge_id)
) ENGINE=InnoDB;

CREATE TABLE xp_transactions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    amount INT NOT NULL,
    source_type VARCHAR(40) NOT NULL,
    source_id BIGINT NULL,
    reason VARCHAR(255) NOT NULL,
    reward_key VARCHAR(160) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_xp_transactions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_xp_transactions_reward UNIQUE (user_id, reward_key),
    INDEX idx_xp_transactions_user_created (user_id, created_at),
    INDEX idx_xp_transactions_source (source_type, source_id)
) ENGINE=InnoDB;

CREATE TABLE streaks (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    current_days INT NOT NULL DEFAULT 0,
    longest_days INT NOT NULL DEFAULT 0,
    last_activity_date DATE NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_streaks_user UNIQUE (user_id),
    CONSTRAINT chk_streaks_days CHECK (current_days >= 0 AND longest_days >= current_days),
    CONSTRAINT fk_streaks_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE challenges (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    title VARCHAR(180) NOT NULL,
    description TEXT NULL,
    target_value INT NOT NULL,
    current_value INT NOT NULL DEFAULT 0,
    challenge_type VARCHAR(32) NOT NULL DEFAULT 'LESSONS_COMPLETED',
    reward_xp INT NOT NULL DEFAULT 0,
    reward_coins INT NOT NULL DEFAULT 0,
    period_type VARCHAR(16) NOT NULL DEFAULT 'ONE_TIME',
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT chk_challenges_values CHECK (target_value > 0 AND current_value >= 0 AND reward_xp >= 0 AND reward_coins >= 0),
    CONSTRAINT chk_challenges_period CHECK (period_type IN ('DAILY', 'WEEKLY', 'MONTHLY', 'ONE_TIME')),
    CONSTRAINT chk_challenges_status CHECK (status IN ('ACTIVE', 'COMPLETED', 'EXPIRED')),
    CONSTRAINT chk_challenges_type CHECK (challenge_type IN
        ('LESSONS_COMPLETED', 'QUIZZES_COMPLETED', 'PERFECT_QUIZZES', 'DAILY_LOGINS')),
    CONSTRAINT chk_challenges_dates CHECK (ends_at > starts_at),
    CONSTRAINT fk_challenges_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_challenges_user_status (user_id, status),
    INDEX idx_challenges_ends_at (ends_at)
) ENGINE=InnoDB;

CREATE TABLE recommendations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    topic_id BIGINT NULL,
    learning_content_id BIGINT NULL,
    recommendation_type VARCHAR(40) NOT NULL,
    rationale TEXT NULL,
    relevance_score DECIMAL(5,4) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT chk_recommendations_score CHECK (relevance_score IS NULL OR relevance_score BETWEEN 0 AND 1),
    CONSTRAINT chk_recommendations_status CHECK (status IN ('PENDING', 'ACCEPTED', 'DISMISSED', 'COMPLETED')),
    CONSTRAINT fk_recommendations_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_recommendations_topic FOREIGN KEY (topic_id) REFERENCES topics (id) ON DELETE SET NULL,
    CONSTRAINT fk_recommendations_content FOREIGN KEY (learning_content_id) REFERENCES learning_contents (id) ON DELETE SET NULL,
    INDEX idx_recommendations_user_status (user_id, status),
    INDEX idx_recommendations_topic (topic_id),
    INDEX idx_recommendations_content (learning_content_id)
) ENGINE=InnoDB;

CREATE TABLE ai_interactions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    subject_id BIGINT NULL,
    topic_id BIGINT NULL,
    learning_objective_id BIGINT NULL,
    interaction_type VARCHAR(40) NOT NULL,
    prompt TEXT NOT NULL,
    response MEDIUMTEXT NULL,
    model_name VARCHAR(120) NULL,
    tokens_used INT NULL,
    result_status VARCHAR(16) NOT NULL DEFAULT 'SUCCESS',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT chk_ai_tokens CHECK (tokens_used IS NULL OR tokens_used >= 0),
    CONSTRAINT chk_ai_interaction_status CHECK (result_status IN ('SUCCESS', 'FALLBACK')),
    CONSTRAINT fk_ai_interactions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_ai_interactions_subject FOREIGN KEY (subject_id) REFERENCES subjects (id) ON DELETE SET NULL,
    CONSTRAINT fk_ai_interactions_topic FOREIGN KEY (topic_id) REFERENCES topics (id) ON DELETE SET NULL,
    CONSTRAINT fk_ai_interactions_objective FOREIGN KEY (learning_objective_id) REFERENCES learning_objectives (id) ON DELETE SET NULL,
    INDEX idx_ai_interactions_user_created (user_id, created_at)
) ENGINE=InnoDB;

CREATE TABLE notifications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    notification_type VARCHAR(40) NOT NULL,
    title VARCHAR(180) NOT NULL,
    message TEXT NOT NULL,
    dedupe_key VARCHAR(120) NULL,
    read_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_notifications_user_dedupe UNIQUE (user_id, dedupe_key),
    INDEX idx_notifications_user_read_created (user_id, read_at, created_at)
) ENGINE=InnoDB;

CREATE TABLE auth_sessions (
    jti VARCHAR(36) NOT NULL,
    user_id BIGINT NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (jti),
    CONSTRAINT fk_auth_sessions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_auth_sessions_user_active (user_id, revoked_at, expires_at)
) ENGINE=InnoDB;

CREATE TABLE password_reset_tokens (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    token_hash CHAR(64) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    used_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_password_reset_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_password_reset_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_password_reset_tokens_user_expiry (user_id, used_at, expires_at)
) ENGINE=InnoDB;
