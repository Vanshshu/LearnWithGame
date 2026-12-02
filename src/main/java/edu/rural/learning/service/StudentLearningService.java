package edu.rural.learning.service;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
@Transactional(readOnly = true)
public class StudentLearningService {

    private final JdbcTemplate jdbcTemplate;

    public StudentLearningService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<SubjectResponse> getSubjects(long userId) {
        return jdbcTemplate.query("""
                SELECT s.id, s.name, s.description,
                       COUNT(DISTINCT t.id) AS total_topics,
                       COUNT(DISTINCT CASE
                           WHEN COALESCE(o.total_objectives, 0) > 0
                            AND o.completed_objectives = o.total_objectives THEN t.id
                       END) AS completed_topics,
                       COALESCE(SUM(o.estimated_minutes), 0) AS estimated_minutes,
                       CASE WHEN COALESCE(SUM(o.total_objectives), 0) = 0 THEN 0
                            ELSE ROUND(100.0 * SUM(o.completed_objectives) / SUM(o.total_objectives))
                       END AS progress_percent
                FROM subjects s
                LEFT JOIN topics t ON t.subject_id = s.id AND t.status = 'PUBLISHED'
                LEFT JOIN (
                    SELECT lo.topic_id,
                           COUNT(lo.id) AS total_objectives,
                           SUM(CASE WHEN p.status = 'COMPLETED' THEN 1 ELSE 0 END) AS completed_objectives,
                           SUM(lo.estimated_learning_time_minutes) AS estimated_minutes
                    FROM learning_objectives lo
                    LEFT JOIN progress p
                           ON p.learning_objective_id = lo.id AND p.user_id = ?
                    WHERE lo.status = 'PUBLISHED'
                    GROUP BY lo.topic_id
                ) o ON o.topic_id = t.id
                GROUP BY s.id, s.name, s.description
                ORDER BY s.name
                """, subjectRowMapper(), userId);
    }

    public SubjectDetailResponse getSubject(long subjectId, long userId) {
        SubjectResponse subject = jdbcTemplate.query("""
                SELECT s.id, s.name, s.description,
                       COUNT(DISTINCT t.id) AS total_topics,
                       COUNT(DISTINCT CASE
                           WHEN COALESCE(o.total_objectives, 0) > 0
                            AND o.completed_objectives = o.total_objectives THEN t.id
                       END) AS completed_topics,
                       COALESCE(SUM(o.estimated_minutes), 0) AS estimated_minutes,
                       CASE WHEN COALESCE(SUM(o.total_objectives), 0) = 0 THEN 0
                            ELSE ROUND(100.0 * SUM(o.completed_objectives) / SUM(o.total_objectives))
                       END AS progress_percent
                FROM subjects s
                LEFT JOIN topics t ON t.subject_id = s.id AND t.status = 'PUBLISHED'
                LEFT JOIN (
                    SELECT lo.topic_id,
                           COUNT(lo.id) AS total_objectives,
                           SUM(CASE WHEN p.status = 'COMPLETED' THEN 1 ELSE 0 END) AS completed_objectives,
                           SUM(lo.estimated_learning_time_minutes) AS estimated_minutes
                    FROM learning_objectives lo
                    LEFT JOIN progress p
                           ON p.learning_objective_id = lo.id AND p.user_id = ?
                    WHERE lo.status = 'PUBLISHED'
                    GROUP BY lo.topic_id
                ) o ON o.topic_id = t.id
                WHERE s.id = ?
                GROUP BY s.id, s.name, s.description
                """, subjectRowMapper(), userId, subjectId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Subject not found"));

        List<TopicResponse> topics = jdbcTemplate.query("""
                SELECT t.id, t.title, t.description, t.difficulty, t.estimated_learning_time_minutes,
                       t.status, t.prerequisite_topic_id, prerequisite.title AS prerequisite_title,
                       COUNT(lo.id) AS total_objectives,
                       SUM(CASE WHEN p.status = 'COMPLETED' THEN 1 ELSE 0 END) AS completed_objectives,
                       CASE WHEN COUNT(lo.id) = 0 THEN 0
                            ELSE ROUND(100.0 * SUM(CASE WHEN p.status = 'COMPLETED' THEN 1 ELSE 0 END)
                                      / COUNT(lo.id)) END AS progress_percent
                FROM topics t
                LEFT JOIN topics prerequisite ON prerequisite.id = t.prerequisite_topic_id
                LEFT JOIN learning_objectives lo
                       ON lo.topic_id = t.id AND lo.status = 'PUBLISHED'
                LEFT JOIN progress p ON p.learning_objective_id = lo.id AND p.user_id = ?
                WHERE t.subject_id = ? AND t.status = 'PUBLISHED'
                GROUP BY t.id, t.title, t.description, t.difficulty, t.estimated_learning_time_minutes,
                         t.status, t.prerequisite_topic_id, prerequisite.title
                ORDER BY t.sort_order, t.id
                """, topicRowMapper(), userId, subjectId);
        return new SubjectDetailResponse(subject, topics);
    }

    public TopicDetailResponse getTopic(long topicId, long userId) {
        TopicResponse topic = jdbcTemplate.query("""
                SELECT t.id, t.title, t.description, t.difficulty, t.estimated_learning_time_minutes,
                       t.status, t.prerequisite_topic_id, prerequisite.title AS prerequisite_title,
                       COUNT(lo.id) AS total_objectives,
                       SUM(CASE WHEN p.status = 'COMPLETED' THEN 1 ELSE 0 END) AS completed_objectives,
                       CASE WHEN COUNT(lo.id) = 0 THEN 0
                            ELSE ROUND(100.0 * SUM(CASE WHEN p.status = 'COMPLETED' THEN 1 ELSE 0 END)
                                      / COUNT(lo.id)) END AS progress_percent
                FROM topics t
                LEFT JOIN topics prerequisite ON prerequisite.id = t.prerequisite_topic_id
                LEFT JOIN learning_objectives lo
                       ON lo.topic_id = t.id AND lo.status = 'PUBLISHED'
                LEFT JOIN progress p ON p.learning_objective_id = lo.id AND p.user_id = ?
                WHERE t.id = ? AND t.status = 'PUBLISHED'
                GROUP BY t.id, t.title, t.description, t.difficulty, t.estimated_learning_time_minutes,
                         t.status, t.prerequisite_topic_id, prerequisite.title
                """, topicRowMapper(), userId, topicId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Topic not found"));

        List<ObjectiveResponse> objectives = jdbcTemplate.query("""
                SELECT lo.id, lo.code, lo.description, lo.difficulty, lo.prerequisite_objective_id,
                       prerequisite.code AS prerequisite_code, lo.estimated_learning_time_minutes,
                       lo.status, lo.mastery_threshold, COALESCE(p.status, 'NOT_STARTED') AS progress_status,
                       COALESCE(p.mastery_score, 0) AS mastery_score
                FROM learning_objectives lo
                LEFT JOIN learning_objectives prerequisite ON prerequisite.id = lo.prerequisite_objective_id
                LEFT JOIN progress p ON p.learning_objective_id = lo.id AND p.user_id = ?
                WHERE lo.topic_id = ? AND lo.status = 'PUBLISHED'
                ORDER BY lo.id
                """, (rs, rowNum) -> new ObjectiveResponse(
                rs.getLong("id"),
                rs.getString("code"),
                rs.getString("description"),
                rs.getString("difficulty"),
                nullableLong(rs, "prerequisite_objective_id"),
                rs.getString("prerequisite_code"),
                rs.getInt("estimated_learning_time_minutes"),
                rs.getString("status"),
                rs.getBigDecimal("mastery_threshold"),
                rs.getString("progress_status"),
                rs.getBigDecimal("mastery_score")), userId, topicId);
        return new TopicDetailResponse(topic, objectives);
    }

    public DashboardResponse getDashboard(long userId, String username) {
        LearnerStats learner = jdbcTemplate.query("""
                SELECT COALESCE((SELECT p.display_name FROM profiles p WHERE p.user_id = ?), ?)
                           AS display_name,
                       COALESCE((SELECT p.coins FROM profiles p WHERE p.user_id = ?), 0) AS coins,
                       COALESCE((SELECT SUM(x.amount) FROM xp_transactions x WHERE x.user_id = ?), 0) AS xp,
                       COALESCE((SELECT st.current_days FROM streaks st WHERE st.user_id = ?), 0)
                           AS current_streak,
                       COALESCE((SELECT ROUND(100.0 * SUM(CASE WHEN pr.status = 'COMPLETED' THEN 1 ELSE 0 END)
                                          / NULLIF(COUNT(lo.id), 0))
                                 FROM learning_objectives lo
                                 LEFT JOIN progress pr
                                        ON pr.learning_objective_id = lo.id AND pr.user_id = ?
                                 WHERE lo.status = 'PUBLISHED'), 0) AS overall_progress,
                       (SELECT COUNT(*) FROM learning_objectives lo
                        JOIN progress pr ON pr.learning_objective_id = lo.id
                        WHERE pr.user_id = ? AND pr.status = 'COMPLETED' AND lo.status = 'PUBLISHED')
                           AS completed_objectives,
                       (SELECT COUNT(*) FROM quiz_attempts qa
                        WHERE qa.user_id = ? AND qa.status = 'COMPLETED') AS quizzes_taken,
                       (SELECT COALESCE(ROUND(AVG(qa.score_percent)), 0) FROM quiz_attempts qa
                        WHERE qa.user_id = ? AND qa.status = 'COMPLETED') AS average_quiz_score,
                       (SELECT COALESCE(SUM(lo.estimated_learning_time_minutes), 0)
                        FROM learning_objectives lo
                        JOIN progress pr ON pr.learning_objective_id = lo.id
                        WHERE pr.user_id = ? AND pr.status = 'COMPLETED' AND lo.status = 'PUBLISHED')
                           AS learning_minutes
                """, (rs, rowNum) -> new LearnerStats(
                rs.getString("display_name"),
                rs.getInt("coins"),
                rs.getLong("xp"),
                rs.getInt("current_streak"),
                rs.getInt("overall_progress"),
                rs.getInt("completed_objectives"),
                rs.getInt("quizzes_taken"),
                rs.getInt("average_quiz_score"),
                rs.getInt("learning_minutes")),
                userId, username, userId, userId, userId, userId, userId, userId, userId, userId).get(0);

        ContinueLearning continueLearning = jdbcTemplate.query("""
                SELECT t.id AS topic_id, t.title AS topic_title, s.id AS subject_id, s.name AS subject_name,
                       lo.id AS objective_id, lo.description AS objective_description,
                       lo.estimated_learning_time_minutes, p.mastery_score
                FROM progress p
                JOIN learning_objectives lo ON lo.id = p.learning_objective_id
                JOIN topics t ON t.id = lo.topic_id
                JOIN subjects s ON s.id = t.subject_id
                WHERE p.user_id = ? AND p.status = 'IN_PROGRESS'
                  AND lo.status = 'PUBLISHED' AND t.status = 'PUBLISHED'
                ORDER BY p.updated_at DESC, p.id DESC
                LIMIT 1
                """, (rs, rowNum) -> new ContinueLearning(
                rs.getLong("topic_id"), rs.getString("topic_title"),
                rs.getLong("subject_id"), rs.getString("subject_name"),
                rs.getLong("objective_id"), rs.getString("objective_description"),
                rs.getInt("estimated_learning_time_minutes"), rs.getBigDecimal("mastery_score")), userId)
                .stream().findFirst().orElse(null);

        TopicRecommendation recommendation = jdbcTemplate.query("""
                SELECT t.id AS topic_id, t.title AS topic_title, t.description, s.id AS subject_id,
                       s.name AS subject_name, t.difficulty, t.estimated_learning_time_minutes
                FROM topics t
                JOIN subjects s ON s.id = t.subject_id
                WHERE t.status = 'PUBLISHED'
                  AND NOT EXISTS (
                      SELECT 1 FROM learning_objectives lo
                      JOIN progress p ON p.learning_objective_id = lo.id AND p.user_id = ?
                      WHERE lo.topic_id = t.id AND p.status IN ('IN_PROGRESS', 'COMPLETED')
                  )
                ORDER BY t.sort_order, t.id
                LIMIT 1
                """, (rs, rowNum) -> new TopicRecommendation(
                rs.getLong("topic_id"), rs.getString("topic_title"), rs.getString("description"),
                rs.getLong("subject_id"), rs.getString("subject_name"), rs.getString("difficulty"),
                rs.getInt("estimated_learning_time_minutes")), userId).stream().findFirst().orElse(null);

        List<QuizResult> quizResults = jdbcTemplate.query("""
                SELECT qa.id, q.title AS quiz_title, t.title AS topic_title, qa.score_percent,
                       qa.completed_at
                FROM quiz_attempts qa
                JOIN quizzes q ON q.id = qa.quiz_id
                JOIN topics t ON t.id = q.topic_id
                WHERE qa.user_id = ? AND qa.status = 'COMPLETED'
                ORDER BY qa.completed_at DESC, qa.id DESC
                LIMIT 5
                """, (rs, rowNum) -> new QuizResult(
                rs.getLong("id"), rs.getString("quiz_title"), rs.getString("topic_title"),
                rs.getBigDecimal("score_percent"), rs.getTimestamp("completed_at") == null
                        ? null : rs.getTimestamp("completed_at").toInstant()), userId);

        List<Achievement> achievements = jdbcTemplate.query("""
                SELECT a.id, b.name, b.description, b.xp_reward, a.earned_at
                FROM achievements a
                JOIN badges b ON b.id = a.badge_id
                WHERE a.user_id = ?
                ORDER BY a.earned_at DESC, a.id DESC
                LIMIT 5
                """, (rs, rowNum) -> new Achievement(
                rs.getLong("id"), rs.getString("name"), rs.getString("description"),
                rs.getInt("xp_reward"), rs.getTimestamp("earned_at").toInstant()), userId);

        DailyChallenge dailyChallenge = jdbcTemplate.query("""
                SELECT id, title, description, target_value, current_value, reward_xp, ends_at
                FROM challenges
                WHERE user_id = ? AND status = 'ACTIVE'
                  AND starts_at <= CURRENT_TIMESTAMP AND ends_at > CURRENT_TIMESTAMP
                ORDER BY ends_at, id
                LIMIT 1
                """, (rs, rowNum) -> new DailyChallenge(
                rs.getLong("id"), rs.getString("title"), rs.getString("description"),
                rs.getInt("target_value"), rs.getInt("current_value"), rs.getInt("reward_xp"),
                rs.getTimestamp("ends_at").toInstant()), userId).stream().findFirst().orElse(null);

        long xp = learner.xp();
        return new DashboardResponse(
                learner.displayName(),
                Math.toIntExact(xp / 500 + 1),
                xp,
                learner.coins(),
                learner.currentStreak(),
                learner.overallProgress(),
                continueLearning,
                recommendation,
                quizResults,
                achievements,
                dailyChallenge,
                getSubjects(userId),
                new LearningStatistics(
                        learner.completedObjectives(),
                        learner.quizzesTaken(),
                        learner.averageQuizScore(),
                        learner.learningMinutes()));
    }

    private RowMapper<SubjectResponse> subjectRowMapper() {
        return (rs, rowNum) -> new SubjectResponse(
                rs.getLong("id"), rs.getString("name"), rs.getString("description"),
                rs.getInt("total_topics"), rs.getInt("completed_topics"),
                rs.getInt("estimated_minutes"), rs.getInt("progress_percent"));
    }

    private RowMapper<TopicResponse> topicRowMapper() {
        return (rs, rowNum) -> new TopicResponse(
                rs.getLong("id"), rs.getString("title"), rs.getString("description"),
                rs.getString("difficulty"), rs.getInt("estimated_learning_time_minutes"),
                rs.getString("status"), nullableLong(rs, "prerequisite_topic_id"),
                rs.getString("prerequisite_title"), rs.getInt("total_objectives"),
                rs.getInt("completed_objectives"), rs.getInt("progress_percent"));
    }

    private static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    public record SubjectResponse(
            long id, String name, String description, int totalTopics, int completedTopics,
            int estimatedLearningTimeMinutes, int progressPercent) {
    }

    public record SubjectDetailResponse(SubjectResponse subject, List<TopicResponse> topics) {
    }

    public record TopicResponse(
            long id, String title, String description, String difficulty, int estimatedLearningTimeMinutes,
            String status, Long prerequisiteTopicId, String prerequisiteTitle, int totalObjectives,
            int completedObjectives, int progressPercent) {
    }

    public record TopicDetailResponse(TopicResponse topic, List<ObjectiveResponse> objectives) {
    }

    public record ObjectiveResponse(
            long id, String code, String description, String difficulty, Long prerequisiteObjectiveId,
            String prerequisiteCode, int estimatedLearningTimeMinutes, String status,
            BigDecimal masteryThreshold, String progressStatus, BigDecimal masteryScore) {
    }

    public record DashboardResponse(
            String welcomeName, int currentLevel, long xp, int coins, int currentStreak,
            int overallProgressPercent, ContinueLearning continueLearning,
            TopicRecommendation recommendedTopic, List<QuizResult> recentQuizResults,
            List<Achievement> recentAchievements, DailyChallenge dailyChallenge,
            List<SubjectResponse> subjectProgress, LearningStatistics learningStatistics) {
    }

    public record ContinueLearning(
            long topicId, String topicTitle, long subjectId, String subjectName,
            long objectiveId, String objectiveDescription, int estimatedLearningTimeMinutes,
            BigDecimal masteryScore) {
    }

    public record TopicRecommendation(
            long topicId, String title, String description, long subjectId, String subjectName,
            String difficulty, int estimatedLearningTimeMinutes) {
    }

    public record QuizResult(
            long id, String quizTitle, String topicTitle, BigDecimal scorePercent,
            java.time.Instant completedAt) {
    }

    public record Achievement(long id, String name, String description, int xpReward, java.time.Instant earnedAt) {
    }

    public record DailyChallenge(
            long id, String title, String description, int targetValue, int currentValue,
            int rewardXp, java.time.Instant endsAt) {
    }

    public record LearningStatistics(
            int completedObjectives, int quizzesTaken, int averageQuizScorePercent,
            int estimatedLearningMinutes) {
    }

    private record LearnerStats(
            String displayName, int coins, long xp, int currentStreak, int overallProgress,
            int completedObjectives, int quizzesTaken, int averageQuizScore, int learningMinutes) {
    }
}
