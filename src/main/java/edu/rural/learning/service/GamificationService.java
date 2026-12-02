package edu.rural.learning.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
public class GamificationService {

    private static final Set<String> CHALLENGE_TYPES = Set.of(
            "LESSONS_COMPLETED", "QUIZZES_COMPLETED", "PERFECT_QUIZZES", "DAILY_LOGINS");
    private static final int XP_PER_LEVEL = 500;
    private static final int CHALLENGE_REWARD_XP = 50;

    private final JdbcTemplate jdbcTemplate;
    private final NotificationService notificationService;

    public GamificationService(JdbcTemplate jdbcTemplate, NotificationService notificationService) {
        this.jdbcTemplate = jdbcTemplate;
        this.notificationService = notificationService;
    }

    @Transactional
    public void recordDailyLogin(long userId) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        StreakState streak = jdbcTemplate.query("""
                SELECT current_days, longest_days, last_activity_date
                FROM streaks WHERE user_id = ? FOR UPDATE
                """, (rs, rowNum) -> new StreakState(
                rs.getInt("current_days"), rs.getInt("longest_days"),
                rs.getDate("last_activity_date") == null ? null : rs.getDate("last_activity_date").toLocalDate()),
                userId).stream().findFirst().orElse(null);

        if (streak == null) {
            jdbcTemplate.update("""
                    INSERT INTO streaks (user_id, current_days, longest_days, last_activity_date)
                    VALUES (?, 1, 1, ?)
                    """, userId, java.sql.Date.valueOf(today));
        } else if (!today.equals(streak.lastActivityDate())) {
            int currentDays = today.minusDays(1).equals(streak.lastActivityDate())
                    ? streak.currentDays() + 1 : 1;
            jdbcTemplate.update("""
                    UPDATE streaks
                    SET current_days = ?, longest_days = GREATEST(longest_days, ?), last_activity_date = ?
                    WHERE user_id = ?
                    """, currentDays, currentDays, java.sql.Date.valueOf(today), userId);
            if (currentDays >= 7) {
                unlockBadge(userId, "7 Day Streak");
            }
        }

        int dateKey = Integer.parseInt(today.toString().replace("-", ""));
        RewardResult loginReward = awardOnce(
                userId, 10, "DAILY_LOGIN", dateKey, "DAILY_LOGIN:" + today,
                "Daily login reward");
        if (loginReward.awarded()) {
            recordChallengeProgress(userId, "DAILY_LOGINS");
            int currentStreak = jdbcTemplate.queryForObject(
                    "SELECT current_days FROM streaks WHERE user_id = ?", Integer.class, userId);
            notificationService.createOnce(
                    userId, "STREAK_REMINDER", "Keep your streak growing",
                    "You are on a " + currentStreak + "-day learning streak. Come back tomorrow to keep it going.",
                    "STREAK_REMINDER:" + today);
        }
    }

    @Transactional
    public void awardLessonCompleted(long userId, long objectiveId, String objectiveTitle) {
        RewardResult result = awardOnce(userId, 20, "LESSON_COMPLETION", objectiveId,
                "LESSON_COMPLETION:" + objectiveId, "Completed lesson: " + objectiveTitle);
        if (!result.awarded()) {
            return;
        }
        recordChallengeProgress(userId, "LESSONS_COMPLETED");
        long completedObjectives = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM progress
                WHERE user_id = ? AND status = 'COMPLETED'
                """, Long.class, userId);
        if (completedObjectives >= 1) {
            unlockBadge(userId, "First Lesson");
        }
        if (completedObjectives >= 10) {
            unlockBadge(userId, "10 Lessons Completed");
        }
    }

    @Transactional
    public void awardQuizCompleted(long userId, long quizId, long attemptId, BigDecimal scorePercent,
            long timeTakenSeconds, String quizTitle) {
        RewardResult quizReward = awardOnce(userId, 30, "QUIZ_COMPLETION", quizId,
                "QUIZ_COMPLETION:" + quizId, "Completed quiz: " + quizTitle);
        if (quizReward.awarded()) {
            recordChallengeProgress(userId, "QUIZZES_COMPLETED");
        }

        if (scorePercent.compareTo(BigDecimal.valueOf(90)) >= 0) {
            awardOnce(userId, 20, "QUIZ_HIGH_SCORE", quizId,
                    "QUIZ_HIGH_SCORE:" + quizId, "Scored at least 90% on: " + quizTitle);
        }
        if (scorePercent.compareTo(BigDecimal.valueOf(100)) >= 0) {
            recordChallengeProgress(userId, "PERFECT_QUIZZES");
        }

        long completedQuizzes = jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT q.id)
                FROM quizzes q
                JOIN quiz_attempts qa ON qa.quiz_id = q.id
                WHERE qa.user_id = ? AND qa.status = 'COMPLETED'
                """, Long.class, userId);
        if (completedQuizzes >= 10) {
            unlockBadge(userId, "Quiz Master");
        }
        if (scorePercent.compareTo(BigDecimal.valueOf(100)) >= 0) {
            unlockBadge(userId, "Perfect Score");
        }
        if (scorePercent.compareTo(BigDecimal.valueOf(90)) >= 0 && timeTakenSeconds <= 120) {
            unlockBadge(userId, "Fast Learner");
        }

        notificationService.createOnce(
                userId, "QUIZ_RESULT", "Quiz result ready",
                quizTitle + ": " + scorePercent.stripTrailingZeros().toPlainString() + "% score.",
                "QUIZ_RESULT:" + attemptId);
    }

    @Transactional
    public void awardChallengeCompleted(long userId, long challengeId, String title) {
        ChallengeReward reward = jdbcTemplate.query("""
                SELECT reward_xp, reward_coins FROM challenges WHERE id = ? AND user_id = ?
                """, (rs, rowNum) -> new ChallengeReward(rs.getInt("reward_xp"), rs.getInt("reward_coins")),
                challengeId, userId).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("Completed challenge is missing"));
        RewardResult result = awardOnce(userId, reward.xp(), "CHALLENGE_COMPLETION", challengeId,
                "CHALLENGE_COMPLETION:" + challengeId, "Completed challenge: " + title);
        if (result.awarded() && reward.coins() > 0) {
            jdbcTemplate.update("UPDATE profiles SET coins = coins + ? WHERE user_id = ?", reward.coins(), userId);
        }
    }

    @Transactional
    public long createChallenge(
            long userId, String title, String description, String challengeType,
            int targetValue, Instant startsAt, Instant endsAt) {
        if (!CHALLENGE_TYPES.contains(challengeType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported challenge type");
        }
        if (title == null || title.isBlank() || targetValue < 1 || endsAt == null
                || startsAt == null || !endsAt.isAfter(startsAt)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Challenge values or dates are invalid");
        }
        boolean isStudent = Boolean.TRUE.equals(jdbcTemplate.query("""
                SELECT CASE WHEN role = 'STUDENT' THEN TRUE ELSE FALSE END
                FROM users WHERE id = ?
                """, (rs, rowNum) -> rs.getBoolean(1), userId).stream().findFirst().orElse(false));
        if (!isStudent) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Student account not found");
        }
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO challenges
                        (user_id, title, description, target_value, reward_xp, challenge_type, starts_at, ends_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, new String[] { "id" });
            statement.setLong(1, userId);
            statement.setString(2, title);
            statement.setString(3, description);
            statement.setInt(4, targetValue);
            statement.setInt(5, CHALLENGE_REWARD_XP);
            statement.setString(6, challengeType);
            statement.setTimestamp(7, Timestamp.from(startsAt));
            statement.setTimestamp(8, Timestamp.from(endsAt));
            return statement;
        }, keyHolder);
        Number generatedId = keyHolder.getKey();
        if (generatedId == null) {
            throw new IllegalStateException("The database did not return the new challenge ID");
        }
        long challengeId = generatedId.longValue();
        notificationService.createOnce(
                userId, "NEW_CHALLENGE", "A new challenge is ready",
                title + (description == null || description.isBlank() ? "" : ": " + description),
                "NEW_CHALLENGE:" + challengeId);
        return challengeId;
    }

    private void recordChallengeProgress(long userId, String challengeType) {
        List<ChallengeState> activeChallenges = jdbcTemplate.query("""
                SELECT id, title, target_value, current_value
                FROM challenges
                WHERE user_id = ? AND challenge_type = ? AND status = 'ACTIVE'
                  AND starts_at <= CURRENT_TIMESTAMP AND ends_at > CURRENT_TIMESTAMP
                FOR UPDATE
                """, (rs, rowNum) -> new ChallengeState(
                rs.getLong("id"), rs.getString("title"),
                rs.getInt("target_value"), rs.getInt("current_value")), userId, challengeType);
        for (ChallengeState challenge : activeChallenges) {
            int nextValue = Math.min(challenge.currentValue() + 1, challenge.targetValue());
            boolean completed = nextValue >= challenge.targetValue();
            jdbcTemplate.update("""
                    UPDATE challenges
                    SET current_value = ?, status = ?
                    WHERE id = ? AND user_id = ? AND status = 'ACTIVE'
                    """, nextValue, completed ? "COMPLETED" : "ACTIVE", challenge.id(), userId);
            if (completed) {
                awardChallengeCompleted(userId, challenge.id(), challenge.title());
                notificationService.createOnce(
                        userId, "CHALLENGE_COMPLETED", "Challenge completed",
                        "You completed: " + challenge.title() + ". Your reward is ready.",
                        "CHALLENGE_COMPLETED:" + challenge.id());
            }
        }
    }

    private void unlockBadge(long userId, String badgeName) {
        Badge badge = jdbcTemplate.query("""
                SELECT id, name, description, xp_reward, coin_reward
                FROM badges WHERE name = ?
                """, (rs, rowNum) -> new Badge(
                rs.getLong("id"), rs.getString("name"),
                rs.getString("description"), rs.getInt("xp_reward"), rs.getInt("coin_reward")), badgeName)
                .stream().findFirst().orElse(null);
        if (badge == null) {
            throw new IllegalStateException("Required badge definition is missing: " + badgeName);
        }
        try {
            jdbcTemplate.update("""
                    INSERT INTO achievements (user_id, badge_id)
                    VALUES (?, ?)
                    """, userId, badge.id());
        } catch (DuplicateKeyException ignored) {
            return;
        }
        awardOnce(userId, badge.xpReward(), "BADGE", badge.id(),
                "BADGE:" + badge.id(), "Achievement unlocked: " + badge.name());
        if (badge.coinReward() > 0) {
            jdbcTemplate.update("UPDATE profiles SET coins = coins + ? WHERE user_id = ?",
                    badge.coinReward(), userId);
        }
        notificationService.createOnce(
                userId, "ACHIEVEMENT_UNLOCKED", "Achievement unlocked",
                badge.name() + ": " + badge.description(),
                "ACHIEVEMENT_UNLOCKED:" + badge.id());
    }

    private RewardResult awardOnce(
            long userId, int amount, String sourceType, long sourceId, String rewardKey, String reason) {
        if (amount <= 0) {
            return new RewardResult(false, 0, 0);
        }
        long xpBefore = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM xp_transactions WHERE user_id = ?",
                Long.class, userId);
        try {
            jdbcTemplate.update("""
                    INSERT INTO xp_transactions (user_id, amount, source_type, source_id, reason, reward_key)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, userId, amount, sourceType, sourceId, reason, rewardKey);
        } catch (DuplicateKeyException ignored) {
            return new RewardResult(false, 0, xpBefore);
        }
        int coinsUpdated = jdbcTemplate.update(
                "UPDATE profiles SET coins = coins + ? WHERE user_id = ?", amount, userId);
        if (coinsUpdated != 1) {
            throw new IllegalStateException("A profile is required before awarding gamification rewards");
        }
        long xpAfter = xpBefore + amount;
        int oldLevel = calculateLevel(xpBefore);
        int newLevel = calculateLevel(xpAfter);
        if (newLevel > oldLevel) {
            notificationService.createOnce(
                    userId, "LEVEL_UP", "You reached level " + newLevel,
                    "Your learning earned enough experience to reach level " + newLevel + ".",
                    "LEVEL_UP:" + newLevel);
        }
        return new RewardResult(true, amount, xpAfter);
    }

    private int calculateLevel(long xp) {
        return Math.toIntExact(xp / XP_PER_LEVEL + 1);
    }

    private record RewardResult(boolean awarded, int amount, long totalXp) {
    }

    private record StreakState(int currentDays, int longestDays, LocalDate lastActivityDate) {
    }

    private record ChallengeState(long id, String title, int targetValue, int currentValue) {
    }

    private record ChallengeReward(int xp, int coins) {
    }

    private record Badge(long id, String name, String description, int xpReward, int coinReward) {
    }
}
