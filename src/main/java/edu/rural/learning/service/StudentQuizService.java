package edu.rural.learning.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
@Transactional(readOnly = true)
public class StudentQuizService {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final GamificationService gamificationService;
    private final AdaptiveRecommendationService recommendationService;

    public StudentQuizService(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            GamificationService gamificationService,
            AdaptiveRecommendationService recommendationService) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.gamificationService = gamificationService;
        this.recommendationService = recommendationService;
    }

    public QuizDetails getQuiz(long quizId) {
        QuizMetadata quiz = loadPublishedQuiz(quizId);
        List<QuizQuestion> questions = loadQuestions(quizId);
        return new QuizDetails(quiz.id(), quiz.title(), quiz.description(), quiz.passingScore(),
                quiz.timeLimitSeconds(), questions.stream().map(question -> new QuizQuestionView(
                        question.id(), question.prompt(), question.questionType(), question.options(),
                        question.points())).toList());
    }

    @Transactional
    public QuizAttemptResponse startAttempt(long quizId, long userId) {
        QuizMetadata quiz = loadPublishedQuiz(quizId);
        if (loadQuestions(quizId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This quiz has no questions");
        }

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            var statement = connection.prepareStatement(
                    "INSERT INTO quiz_attempts (user_id, quiz_id, status) VALUES (?, ?, 'IN_PROGRESS')",
                    new String[] { "id" });
            statement.setLong(1, userId);
            statement.setLong(2, quizId);
            return statement;
        }, keyHolder);
        Number generatedId = keyHolder.getKey();
        if (generatedId == null) {
            throw new IllegalStateException("The database did not return the new quiz attempt ID");
        }
        Timestamp startedAt = jdbcTemplate.queryForObject(
                "SELECT started_at FROM quiz_attempts WHERE id = ?", Timestamp.class, generatedId.longValue());
        return new QuizAttemptResponse(generatedId.longValue(), quiz.id(), startedAt.toInstant(),
                quiz.timeLimitSeconds());
    }

    @Transactional
    public QuizResultResponse submitAttempt(long attemptId, long userId, SubmitQuizRequest request) {
        QuizAttemptState attempt = jdbcTemplate.query("""
                SELECT qa.id, qa.quiz_id, qa.status, qa.started_at, q.title AS quiz_title,
                       q.topic_id, q.passing_score, q.time_limit_seconds, t.title AS topic_title,
                       t.subject_id
                FROM quiz_attempts qa
                JOIN quizzes q ON q.id = qa.quiz_id
                JOIN topics t ON t.id = q.topic_id
                WHERE qa.id = ? AND qa.user_id = ?
                FOR UPDATE
                """, (rs, rowNum) -> new QuizAttemptState(
                rs.getLong("id"), rs.getLong("quiz_id"), rs.getString("status"),
                rs.getTimestamp("started_at").toInstant(), rs.getString("quiz_title"),
                rs.getLong("topic_id"), rs.getBigDecimal("passing_score"),
                rs.getInt("time_limit_seconds"), rs.getString("topic_title"),
                rs.getLong("subject_id")), attemptId, userId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Quiz attempt not found"));
        if (!"IN_PROGRESS".equals(attempt.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Quiz attempt has already been submitted");
        }

        List<QuizQuestion> questions = loadQuestions(attempt.quizId());
        if (questions.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This quiz no longer has any questions");
        }
        Map<Long, String> submittedAnswers = validateAnswers(request, questions);
        long timeTakenSeconds = Math.max(0, Duration.between(attempt.startedAt(), Instant.now()).getSeconds());
        boolean timeExpired = timeTakenSeconds > attempt.timeLimitSeconds();

        BigDecimal totalPoints = BigDecimal.ZERO;
        BigDecimal earnedPoints = BigDecimal.ZERO;
        int correctCount = 0;
        Map<String, Integer> incorrectCategories = new HashMap<>();
        List<QuestionResult> results = new ArrayList<>();
        for (QuizQuestion question : questions) {
            String answer = submittedAnswers.get(question.id());
            List<String> acceptedAnswers = getAcceptedAnswers(question.correctAnswerJson());
            boolean correct = !timeExpired && answer != null
                    && acceptedAnswers.stream().anyMatch(expected -> answersMatch(answer, expected));
            BigDecimal awardedPoints = correct ? question.points() : BigDecimal.ZERO;
            totalPoints = totalPoints.add(question.points());
            earnedPoints = earnedPoints.add(awardedPoints);
            if (correct) {
                correctCount++;
            } else {
                incorrectCategories.merge(question.category(), 1, Integer::sum);
            }
            jdbcTemplate.update("""
                    INSERT INTO quiz_attempt_answers
                        (attempt_id, question_id, submitted_answer, is_correct, awarded_points)
                    VALUES (?, ?, ?, ?, ?)
                    """, attempt.id(), question.id(), answer, correct, awardedPoints);
            results.add(new QuestionResult(
                    question.id(), question.prompt(), question.questionType(), answer,
                    correct, acceptedAnswers, question.explanation(), awardedPoints, question.points()));
        }

        BigDecimal scorePercent = percentage(earnedPoints, totalPoints);
        BigDecimal accuracyPercent = percentage(BigDecimal.valueOf(correctCount),
                BigDecimal.valueOf(questions.size()));
        boolean passed = scorePercent.compareTo(attempt.passingScore()) >= 0;
        jdbcTemplate.update("""
                UPDATE quiz_attempts
                SET status = 'COMPLETED', score_percent = ?, earned_points = ?, total_points = ?,
                    time_taken_seconds = ?,
                    completed_at = CURRENT_TIMESTAMP
                WHERE id = ? AND user_id = ? AND status = 'IN_PROGRESS'
                """, scorePercent, earnedPoints, totalPoints, timeTakenSeconds, attempt.id(), userId);
        updateStudentProgress(userId, attempt.topicId(), scorePercent, passed);
        AdaptiveRecommendationService.StoredRecommendation recommendation =
                recommendationService.generate(
                        userId, attempt.topicId(), scorePercent, accuracyPercent,
                        timeTakenSeconds, incorrectCategories);
        jdbcTemplate.update(
                "UPDATE quiz_attempts SET recommendation_id = ? WHERE id = ? AND user_id = ?",
                recommendation.id(), attempt.id(), userId);
        gamificationService.awardQuizCompleted(
                userId, attempt.quizId(), attempt.id(), scorePercent, timeTakenSeconds, attempt.quizTitle());
        return loadResult(attempt.id(), userId);
    }

    public QuizResultResponse getResult(long attemptId, long userId) {
        return loadResult(attemptId, userId);
    }

    private QuizResultResponse loadResult(long attemptId, long userId) {
        QuizAttemptState attempt = jdbcTemplate.query("""
                SELECT qa.id, qa.quiz_id, qa.status, qa.started_at, qa.completed_at, qa.time_taken_seconds,
                       qa.recommendation_id,
                       qa.score_percent, qa.earned_points, qa.total_points, q.title AS quiz_title,
                       q.topic_id, q.passing_score, q.time_limit_seconds, t.title AS topic_title,
                       t.subject_id
                FROM quiz_attempts qa
                JOIN quizzes q ON q.id = qa.quiz_id
                JOIN topics t ON t.id = q.topic_id
                WHERE qa.id = ? AND qa.user_id = ?
                """, (rs, rowNum) -> new QuizAttemptState(
                rs.getLong("id"), rs.getLong("quiz_id"), rs.getString("status"),
                rs.getTimestamp("started_at").toInstant(), rs.getString("quiz_title"),
                rs.getLong("topic_id"), rs.getBigDecimal("passing_score"),
                rs.getInt("time_limit_seconds"), rs.getString("topic_title"),
                rs.getLong("subject_id"), rs.getTimestamp("completed_at") == null
                        ? null : rs.getTimestamp("completed_at").toInstant(),
                rs.getBigDecimal("score_percent"), rs.getBigDecimal("earned_points"),
                rs.getBigDecimal("total_points"), rs.getObject("time_taken_seconds") == null
                        ? null : rs.getLong("time_taken_seconds"),
                rs.getObject("recommendation_id") == null ? null : rs.getLong("recommendation_id")),
                attemptId, userId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Quiz attempt not found"));
        if (!"COMPLETED".equals(attempt.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Quiz attempt has not been submitted");
        }

        List<QuestionResult> questionResults = jdbcTemplate.query("""
                SELECT q.id, q.prompt, q.question_type, q.correct_answer_json, q.explanation,
                       q.points, aa.submitted_answer, aa.is_correct, aa.awarded_points
                FROM quiz_attempt_answers aa
                JOIN questions q ON q.id = aa.question_id
                WHERE aa.attempt_id = ?
                ORDER BY q.sort_order, q.id
                """, (rs, rowNum) -> new QuestionResult(
                rs.getLong("id"), rs.getString("prompt"), rs.getString("question_type"),
                rs.getString("submitted_answer"), rs.getBoolean("is_correct"),
                getAcceptedAnswers(rs.getString("correct_answer_json")),
                rs.getString("explanation"), rs.getBigDecimal("awarded_points"),
                rs.getBigDecimal("points")), attemptId);

        long timeTakenSeconds = attempt.timeTakenSeconds() == null ? Math.max(0,
                Duration.between(attempt.startedAt(), attempt.completedAt()).getSeconds())
                : attempt.timeTakenSeconds();
        boolean timeExpired = timeTakenSeconds > attempt.timeLimitSeconds();
        BigDecimal accuracy = percentage(
                BigDecimal.valueOf(questionResults.stream().filter(QuestionResult::correct).count()),
                BigDecimal.valueOf(questionResults.size()));
        TopicPerformance topicPerformance = jdbcTemplate.query("""
                SELECT t.id, t.title,
                       (SELECT MIN(lo.id) FROM learning_objectives lo
                        WHERE lo.topic_id = t.id AND lo.status = 'PUBLISHED') AS first_objective_id,
                       COUNT(previous.id) AS previous_attempts,
                       COALESCE(ROUND(AVG(previous.score_percent), 2), 0) AS previous_average
                FROM topics t
                LEFT JOIN quizzes previous_quiz ON previous_quiz.topic_id = t.id
                LEFT JOIN quiz_attempts previous
                       ON previous.quiz_id = previous_quiz.id
                      AND previous.user_id = ?
                      AND previous.status = 'COMPLETED'
                      AND previous.id <> ?
                WHERE t.id = ?
                GROUP BY t.id, t.title
                """, (rs, rowNum) -> new TopicPerformance(
                rs.getLong("id"), rs.getObject("first_objective_id") == null
                        ? null : rs.getLong("first_objective_id"),
                rs.getString("title"), rs.getInt("previous_attempts"),
                rs.getBigDecimal("previous_average")), userId, attempt.id(), attempt.topicId()).get(0);

        RecommendedNextAction nextAction = attempt.recommendationId() == null
                ? getRecommendedAction(attempt.topicId(), attempt.subjectId(),
                        attempt.scorePercent().compareTo(attempt.passingScore()) >= 0)
                : getStoredRecommendation(attempt.recommendationId(), userId);
        return new QuizResultResponse(
                attempt.id(), attempt.quizId(), attempt.quizTitle(), attempt.scorePercent(),
                attempt.earnedPoints(), attempt.totalPoints(), accuracy,
                attempt.scorePercent().compareTo(attempt.passingScore()) >= 0,
                timeTakenSeconds, attempt.timeLimitSeconds(), timeExpired,
                topicPerformance, nextAction, questionResults);
    }

    private RecommendedNextAction getRecommendedAction(long topicId, long subjectId, boolean passed) {
        if (!passed) {
            return new RecommendedNextAction(
                    "REVIEW_TOPIC", "Review the topic, then try the practice quiz again.",
                    "/topics/" + topicId);
        }
        Long nextTopicId = jdbcTemplate.query("""
                SELECT next_topic.id
                FROM topics current_topic
                JOIN topics next_topic
                  ON next_topic.subject_id = current_topic.subject_id
                 AND next_topic.status = 'PUBLISHED'
                 AND (next_topic.sort_order > current_topic.sort_order
                      OR (next_topic.sort_order = current_topic.sort_order AND next_topic.id > current_topic.id))
                WHERE current_topic.id = ?
                ORDER BY next_topic.sort_order, next_topic.id
                LIMIT 1
                """, (rs, rowNum) -> rs.getLong("id"), topicId).stream().findFirst().orElse(null);
        if (nextTopicId != null) {
            return new RecommendedNextAction(
                    "CONTINUE_LEARNING", "Great work! Continue with the next topic.",
                    "/topics/" + nextTopicId);
        }
        return new RecommendedNextAction(
                "EXPLORE_SUBJECT", "Great work! Explore another topic in this subject.",
                "/subjects/" + subjectId);
    }

    private RecommendedNextAction getStoredRecommendation(long recommendationId, long userId) {
        return jdbcTemplate.query("""
                SELECT r.recommendation_type, r.rationale, r.topic_id
                FROM recommendations r
                WHERE r.id = ? AND r.user_id = ?
                """, (rs, rowNum) -> new RecommendedNextAction(
                rs.getString("recommendation_type"), rs.getString("rationale"),
                "/topics/" + rs.getLong("topic_id")), recommendationId, userId).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("The saved recommendation could not be retrieved"));
    }

    private void updateStudentProgress(long userId, long topicId, BigDecimal score, boolean passed) {
        List<Long> objectiveIds = jdbcTemplate.query("""
                SELECT id FROM learning_objectives
                WHERE topic_id = ? AND status = 'PUBLISHED'
                """, (rs, rowNum) -> rs.getLong("id"), topicId);
        for (Long objectiveId : objectiveIds) {
            String previousStatus = jdbcTemplate.query("""
                    SELECT status FROM progress
                    WHERE user_id = ? AND learning_objective_id = ?
                    """, (rs, rowNum) -> rs.getString("status"), userId, objectiveId)
                    .stream().findFirst().orElse(null);
            int updated = jdbcTemplate.update("""
                    UPDATE progress
                    SET mastery_score = GREATEST(mastery_score, ?),
                        status = CASE WHEN ? THEN 'COMPLETED'
                                      WHEN status = 'COMPLETED' THEN 'COMPLETED'
                                      ELSE 'IN_PROGRESS' END,
                        completed_at = CASE WHEN ? THEN CURRENT_TIMESTAMP ELSE completed_at END,
                        last_accessed_at = CURRENT_TIMESTAMP
                    WHERE user_id = ? AND learning_objective_id = ?
                    """, score, passed, passed, userId, objectiveId);
            if (updated == 0) {
                jdbcTemplate.update("""
                        INSERT INTO progress
                            (user_id, learning_objective_id, mastery_score, status, completed_at, last_accessed_at)
                        VALUES (?, ?, ?, ?, CASE WHEN ? THEN CURRENT_TIMESTAMP ELSE NULL END, CURRENT_TIMESTAMP)
                        """, userId, objectiveId, score, passed ? "COMPLETED" : "IN_PROGRESS", passed);
            }
            if (passed && !"COMPLETED".equals(previousStatus)) {
                String objectiveDescription = jdbcTemplate.queryForObject(
                        "SELECT description FROM learning_objectives WHERE id = ?",
                        String.class, objectiveId);
                gamificationService.awardLessonCompleted(userId, objectiveId, objectiveDescription);
            }
        }
    }

    private Map<Long, String> validateAnswers(SubmitQuizRequest request, List<QuizQuestion> questions) {
        if (request == null || request.answers() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Answers are required");
        }
        Set<Long> validQuestionIds = new HashSet<>();
        questions.forEach(question -> validQuestionIds.add(question.id()));
        Map<Long, String> answers = new HashMap<>();
        for (AnswerSubmission answer : request.answers()) {
            if (answer == null || answer.questionId() == null || !validQuestionIds.contains(answer.questionId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An answer references an invalid question");
            }
            if (answers.containsKey(answer.questionId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A question can only be answered once");
            }
            answers.put(answer.questionId(), answer.answer());
        }
        return answers;
    }

    private List<QuizQuestion> loadQuestions(long quizId) {
        return jdbcTemplate.query("""
                SELECT id, prompt, question_type, options_json, correct_answer_json, explanation, category, points
                FROM questions
                WHERE quiz_id = ?
                ORDER BY sort_order, id
                """, (rs, rowNum) -> new QuizQuestion(
                rs.getLong("id"), rs.getString("prompt"), rs.getString("question_type"),
                parseOptionalJson(rs.getString("options_json")), rs.getString("correct_answer_json"),
                rs.getString("explanation"), rs.getString("category"), rs.getBigDecimal("points")), quizId);
    }

    private QuizMetadata loadPublishedQuiz(long quizId) {
        return jdbcTemplate.query("""
                SELECT q.id, q.title, q.description, q.passing_score, q.time_limit_seconds,
                       q.topic_id
                FROM quizzes q
                JOIN topics t ON t.id = q.topic_id
                WHERE q.id = ? AND q.is_published = TRUE AND t.status = 'PUBLISHED'
                  AND (q.ai_review_id IS NULL OR EXISTS (
                      SELECT 1 FROM ai_content_reviews review
                      WHERE review.id = q.ai_review_id AND review.status = 'APPROVED'
                  ))
                """, (rs, rowNum) -> new QuizMetadata(
                rs.getLong("id"), rs.getString("title"), rs.getString("description"),
                rs.getBigDecimal("passing_score"), rs.getInt("time_limit_seconds"),
                rs.getLong("topic_id")), quizId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Quiz not found"));
    }

    private List<String> getAcceptedAnswers(String correctAnswerJson) {
        JsonNode answer = parseOptionalJson(correctAnswerJson);
        if (answer == null || answer.isNull()) {
            return List.of();
        }
        JsonNode accepted = answer.isObject()
                ? answer.has("acceptedAnswers") ? answer.get("acceptedAnswers")
                : answer.has("answers") ? answer.get("answers")
                : answer.has("answer") ? answer.get("answer")
                : answer.has("value") ? answer.get("value") : answer
                : answer;
        if (accepted.isArray()) {
            List<String> values = new ArrayList<>();
            accepted.forEach(value -> values.add(nodeText(value)));
            return values;
        }
        return List.of(nodeText(accepted));
    }

    private String nodeText(JsonNode value) {
        return value.isTextual() ? value.asText() : value.toString();
    }

    private boolean answersMatch(String submitted, String expected) {
        return normalizeAnswer(submitted).equals(normalizeAnswer(expected));
    }

    private String normalizeAnswer(String answer) {
        return answer.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private JsonNode parseOptionalJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored quiz JSON is not valid", exception);
        }
    }

    private BigDecimal percentage(BigDecimal numerator, BigDecimal denominator) {
        if (denominator.signum() == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return numerator.multiply(BigDecimal.valueOf(100))
                .divide(denominator, 2, RoundingMode.HALF_UP);
    }

    private record QuizMetadata(
            long id, String title, String description, BigDecimal passingScore,
            int timeLimitSeconds, long topicId) {
    }

    private record QuizQuestion(
            long id, String prompt, String questionType, JsonNode options,
            String correctAnswerJson, String explanation, String category, BigDecimal points) {
    }

    private record QuizAttemptState(
            long id, long quizId, String status, Instant startedAt, String quizTitle,
            long topicId, BigDecimal passingScore, int timeLimitSeconds, String topicTitle,
            long subjectId, Instant completedAt, BigDecimal scorePercent,
            BigDecimal earnedPoints, BigDecimal totalPoints, Long timeTakenSeconds, Long recommendationId) {
        private QuizAttemptState(
                long id, long quizId, String status, Instant startedAt, String quizTitle,
                long topicId, BigDecimal passingScore, int timeLimitSeconds, String topicTitle,
                long subjectId) {
            this(id, quizId, status, startedAt, quizTitle, topicId, passingScore, timeLimitSeconds,
                    topicTitle, subjectId, null, null, null, null, null, null);
        }
    }

    public record QuizDetails(
            long id, String title, String description, BigDecimal passingScore,
            int timeLimitSeconds, List<QuizQuestionView> questions) {
    }

    public record QuizQuestionView(
            long id, String prompt, String questionType, JsonNode options, BigDecimal points) {
    }

    public record QuizAttemptResponse(long attemptId, long quizId, Instant startedAt, int timeLimitSeconds) {
    }

    public record SubmitQuizRequest(List<AnswerSubmission> answers) {
    }

    public record AnswerSubmission(Long questionId, String answer) {
    }

    public record QuizResultResponse(
            long attemptId, long quizId, String quizTitle, BigDecimal scorePercent,
            BigDecimal earnedPoints, BigDecimal totalPoints, BigDecimal accuracyPercent,
            boolean passed, long timeTakenSeconds, int timeLimitSeconds, boolean timeExpired,
            TopicPerformance topicPerformance, RecommendedNextAction recommendedNextAction,
            List<QuestionResult> questions) {
    }

    public record QuestionResult(
            long questionId, String prompt, String questionType, String submittedAnswer,
            boolean correct, List<String> correctAnswers, String explanation,
            BigDecimal earnedPoints, BigDecimal totalPoints) {
    }

    public record TopicPerformance(
            long topicId, Long objectiveId, String topicTitle,
            int previousAttempts, BigDecimal previousAverageScorePercent) {
    }

    public record RecommendedNextAction(String action, String message, String path) {
    }
}
