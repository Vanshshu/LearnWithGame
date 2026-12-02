package edu.rural.learning.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class StudentEngagementService {

    private final JdbcTemplate jdbcTemplate;
    private final NotificationService notificationService;

    public StudentEngagementService(JdbcTemplate jdbcTemplate, NotificationService notificationService) {
        this.jdbcTemplate = jdbcTemplate;
        this.notificationService = notificationService;
    }

    public ProgressOverview getProgress(long userId) {
        long totalXp = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM xp_transactions WHERE user_id = ?", Long.class, userId);
        int coins = jdbcTemplate.queryForObject(
                "SELECT coins FROM profiles WHERE user_id = ?", Integer.class, userId);
        int currentStreak = jdbcTemplate.queryForObject(
                "SELECT current_days FROM streaks WHERE user_id = ?", Integer.class, userId);
        int overallProgress = jdbcTemplate.queryForObject("""
                SELECT CASE WHEN COUNT(lo.id) = 0 THEN 0
                            ELSE ROUND(100.0 * SUM(CASE WHEN p.status = 'COMPLETED' THEN 1 ELSE 0 END)
                                       / COUNT(lo.id)) END
                FROM learning_objectives lo
                LEFT JOIN progress p
                       ON p.learning_objective_id = lo.id AND p.user_id = ?
                WHERE lo.status = 'PUBLISHED'
                """, Integer.class, userId);
        List<TopicMastery> topicMastery = jdbcTemplate.query("""
                SELECT t.id, t.title, s.name AS subject_name,
                       COALESCE(ROUND(AVG(p.mastery_score), 2), 0) AS mastery_percent,
                       COUNT(lo.id) AS objective_count,
                       SUM(CASE WHEN p.status = 'COMPLETED' THEN 1 ELSE 0 END) AS completed_count
                FROM topics t
                JOIN subjects s ON s.id = t.subject_id
                LEFT JOIN learning_objectives lo
                       ON lo.topic_id = t.id AND lo.status = 'PUBLISHED'
                LEFT JOIN progress p
                       ON p.learning_objective_id = lo.id AND p.user_id = ?
                WHERE t.status = 'PUBLISHED'
                GROUP BY t.id, t.title, s.name, t.sort_order
                ORDER BY s.name, t.sort_order, t.id
                """, (rs, rowNum) -> new TopicMastery(
                rs.getLong("id"), rs.getString("title"), rs.getString("subject_name"),
                rs.getBigDecimal("mastery_percent"), rs.getInt("objective_count"),
                rs.getInt("completed_count")), userId);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate firstDay = today.minusDays(6);
        Map<LocalDate, Long> xpByDay = new HashMap<>();
        jdbcTemplate.query("""
                SELECT CAST(created_at AS DATE) AS activity_date, SUM(amount) AS earned_xp
                FROM xp_transactions
                WHERE user_id = ? AND created_at >= ?
                GROUP BY CAST(created_at AS DATE)
                """, (RowCallbackHandler) rs ->
                xpByDay.put(rs.getDate("activity_date").toLocalDate(), rs.getLong("earned_xp")),
                userId, Timestamp.valueOf(firstDay.atStartOfDay()));
        List<DailyXp> dailyXp = new ArrayList<>();
        for (LocalDate day = firstDay; !day.isAfter(today); day = day.plusDays(1)) {
            dailyXp.add(new DailyXp(day, xpByDay.getOrDefault(day, 0L)));
        }
        List<XpTransaction> transactions = jdbcTemplate.query("""
                SELECT id, amount, source_type, reason, created_at
                FROM xp_transactions
                WHERE user_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT 20
                """, (rs, rowNum) -> new XpTransaction(
                rs.getLong("id"), rs.getInt("amount"), rs.getString("source_type"),
                rs.getString("reason"), rs.getTimestamp("created_at").toInstant()), userId);
        return new ProgressOverview(
                Math.toIntExact(totalXp / 500 + 1), totalXp, coins, currentStreak,
                overallProgress, topicMastery, dailyXp, transactions);
    }

    public List<AchievementView> getAchievements(long userId) {
        return jdbcTemplate.query("""
                SELECT a.id, b.name, b.description, b.xp_reward, b.coin_reward, a.earned_at
                FROM achievements a
                JOIN badges b ON b.id = a.badge_id
                WHERE a.user_id = ?
                ORDER BY a.earned_at DESC, a.id DESC
                """, (rs, rowNum) -> new AchievementView(
                rs.getLong("id"), rs.getString("name"), rs.getString("description"),
                rs.getInt("xp_reward"), rs.getInt("coin_reward"),
                rs.getTimestamp("earned_at").toInstant()), userId);
    }

    public List<ChallengeView> getChallenges(long userId) {
        return jdbcTemplate.query("""
                SELECT id, title, description, challenge_type, target_value, current_value,
                       reward_xp, reward_coins, period_type, starts_at, ends_at, status
                FROM challenges
                WHERE user_id = ?
                ORDER BY starts_at DESC, id DESC
                """, (rs, rowNum) -> new ChallengeView(
                rs.getLong("id"), rs.getString("title"), rs.getString("description"),
                rs.getString("challenge_type"), rs.getInt("target_value"), rs.getInt("current_value"),
                rs.getInt("reward_xp"), rs.getInt("reward_coins"), rs.getString("period_type"),
                rs.getTimestamp("starts_at").toInstant(),
                rs.getTimestamp("ends_at").toInstant(), rs.getString("status")), userId);
    }

    public List<RecommendationView> getRecommendations(long userId) {
        return jdbcTemplate.query("""
                SELECT r.id, r.recommendation_type, r.rationale, r.relevance_score, r.status,
                       r.created_at, t.id AS topic_id, t.title AS topic_title,
                       s.name AS subject_name, t.difficulty
                FROM recommendations r
                LEFT JOIN topics t ON t.id = r.topic_id
                LEFT JOIN subjects s ON s.id = t.subject_id
                WHERE r.user_id = ?
                ORDER BY r.created_at DESC, r.id DESC
                """, (rs, rowNum) -> new RecommendationView(
                rs.getLong("id"), rs.getString("recommendation_type"), rs.getString("rationale"),
                rs.getBigDecimal("relevance_score"), rs.getString("status"),
                rs.getTimestamp("created_at").toInstant(), nullableLong(rs, "topic_id"),
                rs.getString("topic_title"), rs.getString("subject_name"), rs.getString("difficulty")), userId);
    }

    public List<NotificationView> getNotifications(long userId) {
        return jdbcTemplate.query("""
                SELECT id, notification_type, title, message, read_at, created_at
                FROM notifications
                WHERE user_id = ?
                ORDER BY created_at DESC, id DESC
                """, (rs, rowNum) -> new NotificationView(
                rs.getLong("id"), rs.getString("notification_type"), rs.getString("title"),
                rs.getString("message"), nullableInstant(rs.getTimestamp("read_at")),
                rs.getTimestamp("created_at").toInstant()), userId);
    }

    @Transactional
    public void markNotificationRead(long userId, long notificationId) {
        notificationService.markRead(userId, notificationId);
    }

    @Transactional
    public int markAllNotificationsRead(long userId) {
        return notificationService.markAllRead(userId);
    }

    private static Long nullableLong(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static java.time.Instant nullableInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    public record ProgressOverview(
            int currentLevel, long totalXp, int coins, int currentStreak, int overallProgressPercent,
            List<TopicMastery> topicMastery, List<DailyXp> dailyXp, List<XpTransaction> recentTransactions) {
    }

    public record TopicMastery(
            long topicId, String topicTitle, String subjectName, BigDecimal masteryPercent,
            int objectiveCount, int completedObjectives) {
    }

    public record DailyXp(LocalDate date, long xpEarned) {
    }

    public record XpTransaction(
            long id, int amount, String sourceType, String reason, java.time.Instant createdAt) {
    }

    public record AchievementView(
            long id, String name, String description, int xpReward, int coinReward, java.time.Instant earnedAt) {
    }

    public record ChallengeView(
            long id, String title, String description, String challengeType, int targetValue, int currentValue,
            int rewardXp, int rewardCoins, String periodType, java.time.Instant startsAt,
            java.time.Instant endsAt, String status) {
    }

    public record RecommendationView(
            long id, String type, String rationale, BigDecimal relevanceScore, String status,
            java.time.Instant createdAt, Long topicId, String topicTitle, String subjectName, String difficulty) {
    }

    public record NotificationView(
            long id, String type, String title, String message, java.time.Instant readAt, java.time.Instant createdAt) {
    }
}
