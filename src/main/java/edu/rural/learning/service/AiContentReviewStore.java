package edu.rural.learning.service;

import java.util.ArrayList;
import java.util.List;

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
import com.fasterxml.jackson.databind.node.ObjectNode;

import edu.rural.learning.ai.AiContentModels.GeneratedLesson;
import edu.rural.learning.ai.AiContentModels.GeneratedQuestion;
import edu.rural.learning.ai.AiContentModels.GeneratedQuiz;
import edu.rural.learning.ai.AiContentModels.LearningScope;

@Service
public class AiContentReviewStore {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AiContentReviewStore(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public long saveLesson(long adminId, LearningScope scope, GeneratedLesson lesson) {
        long reviewId = createReview(adminId, scope.objectiveId(), "LESSON", lesson.title());
        int order = 1;
        for (var section : lesson.sections()) {
            jdbcTemplate.update("""
                    INSERT INTO learning_contents
                        (learning_objective_id, ai_review_id, title, content_type, body, sort_order)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, scope.objectiveId(), reviewId, section.title(), section.contentType(),
                    section.body(), order++);
        }
        return reviewId;
    }

    @Transactional
    public long saveQuiz(long adminId, LearningScope scope, GeneratedQuiz quiz) {
        long reviewId = createReview(adminId, scope.objectiveId(), "QUIZ", quiz.title());
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO quizzes
                        (topic_id, created_by, title, description, passing_score, time_limit_seconds,
                         is_published, ai_review_id)
                    VALUES (?, ?, ?, ?, 60, 600, FALSE, ?)
                    """, new String[] { "id" });
            statement.setLong(1, scope.topicId());
            statement.setLong(2, adminId);
            statement.setString(3, quiz.title());
            statement.setString(4, quiz.description());
            statement.setLong(5, reviewId);
            return statement;
        }, keyHolder);
        Number quizId = keyHolder.getKey();
        if (quizId == null) {
            throw new IllegalStateException("The database did not return the generated quiz ID");
        }
        int order = 1;
        for (GeneratedQuestion question : quiz.questions()) {
            jdbcTemplate.update("""
                    INSERT INTO questions
                        (quiz_id, prompt, question_type, options_json, correct_answer_json,
                         explanation, category, points, sort_order)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, quizId.longValue(), question.prompt(), question.questionType(),
                    serialize(question.options()), serialize(question.correctAnswers()),
                    question.explanation(), question.category(), question.points(), order++);
        }
        return reviewId;
    }

    public List<ReviewView> listReviews(String status) {
        if (!List.of("PENDING", "APPROVED", "REJECTED").contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported AI content review status");
        }
        List<ReviewHeader> reviews = jdbcTemplate.query("""
                SELECT r.id, r.objective_id, r.content_kind, r.title, r.status, r.review_note,
                       r.created_at, lo.code AS objective_code, lo.description AS objective_description,
                       s.name AS subject_name, t.title AS topic_title, lo.difficulty
                FROM ai_content_reviews r
                JOIN learning_objectives lo ON lo.id = r.objective_id
                JOIN topics t ON t.id = lo.topic_id
                JOIN subjects s ON s.id = t.subject_id
                WHERE r.status = ?
                ORDER BY r.created_at DESC, r.id DESC
                """, (rs, rowNum) -> new ReviewHeader(
                rs.getLong("id"), rs.getLong("objective_id"), rs.getString("content_kind"),
                rs.getString("title"), rs.getString("status"), rs.getString("review_note"),
                rs.getTimestamp("created_at").toInstant(), rs.getString("objective_code"),
                rs.getString("objective_description"), rs.getString("subject_name"),
                rs.getString("topic_title"), rs.getString("difficulty")), status);
        List<ReviewView> result = new ArrayList<>();
        for (ReviewHeader review : reviews) {
            result.add(new ReviewView(
                    review.id(), review.objectiveId(), review.contentKind(), review.title(), review.status(),
                    review.reviewNote(), review.createdAt(), review.objectiveCode(),
                    review.objectiveDescription(), review.subjectName(), review.topicTitle(),
                    review.difficulty(), loadReviewContent(review.id(), review.contentKind())));
        }
        return result;
    }

    @Transactional
    public void decide(long adminId, long reviewId, boolean approve, String reviewNote) {
        String status = approve ? "APPROVED" : "REJECTED";
        int updated = jdbcTemplate.update("""
                UPDATE ai_content_reviews
                SET status = ?, reviewed_by = ?, reviewed_at = CURRENT_TIMESTAMP, review_note = ?
                WHERE id = ? AND status = 'PENDING'
                """, status, adminId, reviewNote, reviewId);
        if (updated == 0) {
            boolean exists = Boolean.TRUE.equals(jdbcTemplate.query("""
                    SELECT TRUE FROM ai_content_reviews WHERE id = ?
                    """, (rs, rowNum) -> rs.getBoolean(1), reviewId).stream().findFirst().orElse(false));
            if (!exists) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "AI content review not found");
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "AI content has already been reviewed");
        }
        if (approve) {
            jdbcTemplate.update(
                    "UPDATE quizzes SET is_published = TRUE WHERE ai_review_id = ?", reviewId);
        } else {
            jdbcTemplate.update(
                    "UPDATE quizzes SET is_published = FALSE WHERE ai_review_id = ?", reviewId);
        }
    }

    private long createReview(long adminId, long objectiveId, String kind, String title) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO ai_content_reviews
                        (objective_id, content_kind, title, status, generated_by)
                    VALUES (?, ?, ?, 'PENDING', ?)
                    """, new String[] { "id" });
            statement.setLong(1, objectiveId);
            statement.setString(2, kind);
            statement.setString(3, title);
            statement.setLong(4, adminId);
            return statement;
        }, keyHolder);
        Number generatedId = keyHolder.getKey();
        if (generatedId == null) {
            throw new IllegalStateException("The database did not return the AI review ID");
        }
        return generatedId.longValue();
    }

    private JsonNode loadReviewContent(long reviewId, String kind) {
        ObjectNode content = objectMapper.createObjectNode();
        if ("LESSON".equals(kind)) {
            content.set("sections", objectMapper.valueToTree(jdbcTemplate.query("""
                    SELECT id, content_type, title, body
                    FROM learning_contents WHERE ai_review_id = ?
                    ORDER BY sort_order, id
                    """, (rs, rowNum) -> new LessonReviewSection(
                    rs.getLong("id"), rs.getString("content_type"),
                    rs.getString("title"), rs.getString("body")), reviewId)));
        } else {
            Long quizId = jdbcTemplate.query("""
                    SELECT id FROM quizzes WHERE ai_review_id = ?
                    """, (rs, rowNum) -> rs.getLong("id"), reviewId).stream().findFirst()
                    .orElseThrow(() -> new IllegalStateException("AI quiz review has no saved quiz"));
            content.set("questions", objectMapper.valueToTree(jdbcTemplate.query("""
                    SELECT id, question_type, prompt, options_json, correct_answer_json,
                           explanation, category, points
                    FROM questions WHERE quiz_id = ? ORDER BY sort_order, id
                    """, (rs, rowNum) -> new QuestionReview(
                    rs.getLong("id"), rs.getString("question_type"), rs.getString("prompt"),
                    parseJson(rs.getString("options_json")), parseJson(rs.getString("correct_answer_json")),
                    rs.getString("explanation"), rs.getString("category"), rs.getBigDecimal("points")), quizId)));
        }
        return content;
    }

    private JsonNode parseJson(String json) {
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Saved AI review content is not valid JSON", exception);
        }
    }

    private String serialize(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("AI quiz data could not be serialized", exception);
        }
    }

    private record ReviewHeader(
            long id, long objectiveId, String contentKind, String title, String status,
            String reviewNote, java.time.Instant createdAt, String objectiveCode,
            String objectiveDescription, String subjectName, String topicTitle, String difficulty) {
    }

    public record LessonReviewSection(long id, String contentType, String title, String body) {
    }

    public record QuestionReview(
            long id, String questionType, String prompt, JsonNode options, JsonNode correctAnswers,
            String explanation, String category, java.math.BigDecimal points) {
    }

    public record ReviewView(
            long id, long objectiveId, String contentKind, String title, String status,
            String reviewNote, java.time.Instant createdAt, String objectiveCode,
            String objectiveDescription, String subjectName, String topicTitle, String difficulty,
            JsonNode content) {
    }
}
