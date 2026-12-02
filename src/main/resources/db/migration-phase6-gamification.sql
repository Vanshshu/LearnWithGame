USE gamified_learning;

ALTER TABLE questions
    ADD COLUMN category VARCHAR(100) NOT NULL DEFAULT 'General';

ALTER TABLE quiz_attempts
    ADD COLUMN recommendation_id BIGINT NULL;

ALTER TABLE xp_transactions
    ADD COLUMN reward_key VARCHAR(160) NULL,
    ADD CONSTRAINT uq_xp_transactions_reward UNIQUE (user_id, reward_key);

ALTER TABLE challenges
    ADD COLUMN challenge_type VARCHAR(32) NOT NULL DEFAULT 'LESSONS_COMPLETED',
    ADD CONSTRAINT chk_challenges_type CHECK (challenge_type IN
        ('LESSONS_COMPLETED', 'QUIZZES_COMPLETED', 'PERFECT_QUIZZES', 'DAILY_LOGINS'));

ALTER TABLE notifications
    ADD COLUMN dedupe_key VARCHAR(120) NULL,
    ADD CONSTRAINT uq_notifications_user_dedupe UNIQUE (user_id, dedupe_key);

INSERT IGNORE INTO badges (name, description, xp_reward, criteria_json) VALUES
    ('First Lesson', 'Complete your first learning objective.', 25, '{"completedObjectives":1}'),
    ('7 Day Streak', 'Learn on seven consecutive days.', 50, '{"consecutiveDays":7}'),
    ('Quiz Master', 'Complete ten different quizzes.', 50, '{"completedQuizzes":10}'),
    ('10 Lessons Completed', 'Complete ten learning objectives.', 50, '{"completedObjectives":10}'),
    ('Perfect Score', 'Earn a perfect score on a quiz.', 25, '{"scorePercent":100}'),
    ('Fast Learner', 'Score at least 90% on a quiz in two minutes or less.', 50,
        '{"scorePercentAtLeast":90,"timeLimitSeconds":120}');
