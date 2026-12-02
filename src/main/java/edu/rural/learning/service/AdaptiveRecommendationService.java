package edu.rural.learning.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.rural.learning.service.AdaptiveLearningService.AdaptiveDecision;
import edu.rural.learning.service.AdaptiveLearningService.AdaptiveInput;

@Service
public class AdaptiveRecommendationService {

    private final JdbcTemplate jdbcTemplate;
    private final AdaptiveLearningService adaptiveLearningService;
    private final NotificationService notificationService;

    public AdaptiveRecommendationService(
            JdbcTemplate jdbcTemplate,
            AdaptiveLearningService adaptiveLearningService,
            NotificationService notificationService) {
        this.jdbcTemplate = jdbcTemplate;
        this.adaptiveLearningService = adaptiveLearningService;
        this.notificationService = notificationService;
    }

    @Transactional
    public StoredRecommendation generate(
            long userId, long topicId, BigDecimal scorePercent, BigDecimal accuracyPercent,
            long timeSpentSeconds, Map<String, Integer> incorrectCategories) {
        TopicContext topic = jdbcTemplate.query("""
                SELECT t.id, t.title, t.difficulty, t.subject_id
                FROM topics t
                WHERE t.id = ? AND t.status = 'PUBLISHED'
                """, (rs, rowNum) -> new TopicContext(
                rs.getLong("id"), rs.getString("title"),
                rs.getString("difficulty"), rs.getLong("subject_id")), topicId)
                .stream().findFirst().orElseThrow(() ->
                        new IllegalStateException("A published topic is required to recommend learning content"));

        List<BigDecimal> recentScores = jdbcTemplate.query("""
                SELECT qa.score_percent
                FROM quiz_attempts qa
                JOIN quizzes q ON q.id = qa.quiz_id
                WHERE qa.user_id = ? AND q.topic_id = ? AND qa.status = 'COMPLETED'
                ORDER BY qa.completed_at DESC, qa.id DESC
                LIMIT 3
                """, (rs, rowNum) -> rs.getBigDecimal("score_percent"), userId, topicId);
        BigDecimal recentAverage = recentScores.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (!recentScores.isEmpty()) {
            recentAverage = recentAverage.divide(BigDecimal.valueOf(recentScores.size()), 2, RoundingMode.HALF_UP);
        }
        long attemptCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM quiz_attempts qa
                JOIN quizzes q ON q.id = qa.quiz_id
                WHERE qa.user_id = ? AND q.topic_id = ? AND qa.status = 'COMPLETED'
                """, Long.class, userId, topicId);
        BigDecimal topicMastery = jdbcTemplate.queryForObject("""
                SELECT COALESCE(ROUND(AVG(p.mastery_score), 2), 0)
                FROM learning_objectives lo
                LEFT JOIN progress p
                       ON p.learning_objective_id = lo.id AND p.user_id = ?
                WHERE lo.topic_id = ? AND lo.status = 'PUBLISHED'
                """, BigDecimal.class, userId, topicId);

        AdaptiveInput input = new AdaptiveInput(
                scorePercent, accuracyPercent, recentAverage, recentScores.size(),
                Math.toIntExact(attemptCount), topicMastery, timeSpentSeconds, incorrectCategories);
        AdaptiveDecision decision = adaptiveLearningService.evaluate(input);
        TargetTopic target = chooseTarget(topic, userId, decision.difficultyAction());
        String rationale = decision.rationale() + " Selected lesson: " + target.title() + " ("
                + target.difficulty().toLowerCase() + ")."
                + (target.id() == topic.id() && "HARDER".equals(decision.difficultyAction())
                        ? " No higher-difficulty topic with completed prerequisites is available yet." : "");

        BigDecimal relevance = scorePercent.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO recommendations
                        (user_id, topic_id, recommendation_type, rationale, relevance_score, status)
                    VALUES (?, ?, ?, ?, ?, 'PENDING')
                    """, new String[] { "id" });
            statement.setLong(1, userId);
            statement.setLong(2, target.id());
            statement.setString(3, decision.recommendationType());
            statement.setString(4, rationale);
            statement.setBigDecimal(5, relevance);
            return statement;
        }, keyHolder);
        Number generatedId = keyHolder.getKey();
        if (generatedId == null) {
            throw new IllegalStateException("The database did not return the recommendation ID");
        }
        long recommendationId = generatedId.longValue();
        notificationService.createOnce(
                userId, "RECOMMENDED_LESSON", "A lesson picked for you",
                rationale, "RECOMMENDED_LESSON:" + recommendationId);
        return new StoredRecommendation(
                recommendationId, target.id(), target.title(), decision.recommendationType(),
                decision.difficultyAction(), rationale);
    }

    private TargetTopic chooseTarget(TopicContext current, long userId, String difficultyAction) {
        List<TargetTopic> candidates = jdbcTemplate.query("""
                SELECT t.id, t.title, t.difficulty, t.sort_order
                FROM topics t
                WHERE t.subject_id = ? AND t.status = 'PUBLISHED' AND t.id <> ?
                  AND (t.prerequisite_topic_id IS NULL OR NOT EXISTS (
                      SELECT pre.id
                      FROM learning_objectives pre
                      LEFT JOIN progress p
                             ON p.learning_objective_id = pre.id AND p.user_id = ?
                      WHERE pre.topic_id = t.prerequisite_topic_id
                        AND pre.status = 'PUBLISHED'
                        AND COALESCE(p.status, 'NOT_STARTED') <> 'COMPLETED'
                  ))
                ORDER BY t.sort_order, t.id
                """, (rs, rowNum) -> new TargetTopic(
                rs.getLong("id"), rs.getString("title"),
                rs.getString("difficulty"), rs.getInt("sort_order")),
                current.subjectId(), current.id(), userId);

        int currentRank = difficultyRank(current.difficulty());
        if ("EASIER".equals(difficultyAction)) {
            return candidates.stream()
                    .filter(candidate -> difficultyRank(candidate.difficulty()) < currentRank)
                    .max(Comparator.comparingInt((TargetTopic candidate) -> difficultyRank(candidate.difficulty()))
                            .thenComparingInt(candidate -> -candidate.sortOrder()))
                    .orElse(new TargetTopic(current.id(), current.title(), current.difficulty(), 0));
        }
        if ("HARDER".equals(difficultyAction)) {
            return candidates.stream()
                    .filter(candidate -> difficultyRank(candidate.difficulty()) > currentRank)
                    .min(Comparator.comparingInt((TargetTopic candidate) -> difficultyRank(candidate.difficulty()))
                            .thenComparingInt(TargetTopic::sortOrder))
                    .orElse(new TargetTopic(current.id(), current.title(), current.difficulty(), 0));
        }
        return new TargetTopic(current.id(), current.title(), current.difficulty(), 0);
    }

    private int difficultyRank(String difficulty) {
        return switch (difficulty) {
            case "BEGINNER" -> 0;
            case "INTERMEDIATE" -> 1;
            case "ADVANCED" -> 2;
            default -> throw new IllegalStateException("Unsupported topic difficulty: " + difficulty);
        };
    }

    private record TopicContext(long id, String title, String difficulty, long subjectId) {
    }

    private record TargetTopic(long id, String title, String difficulty, int sortOrder) {
    }

    public record StoredRecommendation(
            long id, long topicId, String topicTitle, String type, String difficultyAction, String rationale) {
    }
}
