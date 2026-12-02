package edu.rural.learning.service;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
@Transactional(readOnly = true)
public class StudentContentService {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final GamificationService gamificationService;

    public StudentContentService(
            JdbcTemplate jdbcTemplate, ObjectMapper objectMapper, GamificationService gamificationService) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.gamificationService = gamificationService;
    }

    public LearningContentResponse getContent(long objectiveId, long userId) {
        LearningContentRow content = jdbcTemplate.query("""
                SELECT lo.id AS objective_id, lo.description AS objective_description,
                       t.id AS topic_id, t.title AS topic_title, s.name AS subject_name,
                       COALESCE(p.status, 'NOT_STARTED') AS progress_status
                FROM learning_objectives lo
                JOIN topics t ON t.id = lo.topic_id
                JOIN subjects s ON s.id = t.subject_id
                LEFT JOIN progress p ON p.learning_objective_id = lo.id AND p.user_id = ?
                WHERE lo.id = ? AND lo.status = 'PUBLISHED' AND t.status = 'PUBLISHED'
                """, (rs, rowNum) -> new LearningContentRow(
                rs.getLong("objective_id"),
                rs.getString("objective_description"),
                rs.getLong("topic_id"),
                rs.getString("topic_title"),
                rs.getString("subject_name"),
                rs.getString("progress_status")), userId, objectiveId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Learning objective not found"));

        List<ContentSection> sections = jdbcTemplate.query("""
                SELECT id, content_type, title, body, media_url, interactive_data_json
                FROM learning_contents
                WHERE learning_objective_id = ?
                  AND (ai_review_id IS NULL OR EXISTS (
                      SELECT 1 FROM ai_content_reviews review
                      WHERE review.id = learning_contents.ai_review_id AND review.status = 'APPROVED'
                  ))
                ORDER BY sort_order, id
                """, (rs, rowNum) -> new ContentSection(
                rs.getLong("id"), rs.getString("content_type"), rs.getString("title"),
                rs.getString("body"), rs.getString("media_url"),
                parseOptionalJson(rs.getString("interactive_data_json")),
                listContentReferences(rs.getLong("id"))), content.objectiveId());
        Long previousObjectiveId = findAdjacentObjective(content.topicId(), content.objectiveId(), true);
        Long nextObjectiveId = findAdjacentObjective(content.topicId(), content.objectiveId(), false);
        Long practiceQuizId = jdbcTemplate.query("""
                SELECT id FROM quizzes
                WHERE topic_id = ? AND is_published = TRUE
                ORDER BY id
                LIMIT 1
                """, (rs, rowNum) -> rs.getLong("id"), content.topicId()).stream().findFirst().orElse(null);

        return new LearningContentResponse(
                content.objectiveId(), content.objectiveDescription(),
                content.topicId(), content.topicTitle(), content.subjectName(),
                content.progressStatus().equals("COMPLETED"), sections,
                previousObjectiveId, nextObjectiveId, practiceQuizId);
    }

    public ContentReferenceDownload getContentReference(long referenceId) {
        return jdbcTemplate.query("""
                SELECT reference.id, reference.file_name, reference.content_type, reference.file_data
                FROM learning_content_references reference
                JOIN learning_contents content ON content.id = reference.learning_content_id
                JOIN learning_objectives objective ON objective.id = content.learning_objective_id
                JOIN topics topic ON topic.id = objective.topic_id
                LEFT JOIN ai_content_reviews review ON review.id = content.ai_review_id
                WHERE reference.id = ? AND objective.status = 'PUBLISHED' AND topic.status = 'PUBLISHED'
                  AND (content.ai_review_id IS NULL OR review.status = 'APPROVED')
                """, (rs, rowNum) -> new ContentReferenceDownload(
                rs.getLong("id"), rs.getString("file_name"), rs.getString("content_type"),
                rs.getBytes("file_data")), referenceId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reference file not found"));
    }

    @Transactional
    public CompletionResponse markObjectiveComplete(long objectiveId, long userId) {
        ObjectiveCompletion objective = jdbcTemplate.query("""
                SELECT lo.id, lo.description
                FROM learning_objectives lo
                JOIN topics t ON t.id = lo.topic_id
                WHERE lo.id = ? AND lo.status = 'PUBLISHED' AND t.status = 'PUBLISHED'
                """, (rs, rowNum) -> new ObjectiveCompletion(
                rs.getLong("id"), rs.getString("description")), objectiveId).stream().findFirst().orElse(null);
        if (objective == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Learning objective not found");
        }

        int updated = jdbcTemplate.update("""
                UPDATE progress
                SET mastery_score = 100, status = 'COMPLETED',
                    completed_at = CURRENT_TIMESTAMP, last_accessed_at = CURRENT_TIMESTAMP
                WHERE user_id = ? AND learning_objective_id = ?
                """, userId, objectiveId);
        if (updated == 0) {
            jdbcTemplate.update("""
                    INSERT INTO progress
                        (user_id, learning_objective_id, mastery_score, status, completed_at, last_accessed_at)
                    VALUES (?, ?, 100, 'COMPLETED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, userId, objectiveId);
        }
        gamificationService.awardLessonCompleted(userId, objectiveId, objective.description());
        return new CompletionResponse(objectiveId, "COMPLETED", true);
    }

    private Long findAdjacentObjective(long topicId, long objectiveId, boolean previous) {
        String comparator = previous ? "<" : ">";
        String direction = previous ? "DESC" : "ASC";
        String sql = """
                SELECT id FROM learning_objectives
                WHERE topic_id = ? AND status = 'PUBLISHED' AND id %s ?
                  AND EXISTS (SELECT 1 FROM learning_contents lc
                              WHERE lc.learning_objective_id = learning_objectives.id
                                AND (lc.ai_review_id IS NULL OR EXISTS (
                                    SELECT 1 FROM ai_content_reviews review
                                    WHERE review.id = lc.ai_review_id AND review.status = 'APPROVED'
                                )))
                ORDER BY id %s
                LIMIT 1
                """.formatted(comparator, direction);
        return jdbcTemplate.query(sql, (rs, rowNum) -> rs.getLong("id"), topicId, objectiveId)
                .stream().findFirst().orElse(null);
    }

    private JsonNode parseOptionalJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored interactive learning data is not valid JSON", exception);
        }
    }

    private List<ContentReference> listContentReferences(long contentId) {
        return jdbcTemplate.query("""
                SELECT id, file_name, content_type
                FROM learning_content_references WHERE learning_content_id = ?
                ORDER BY created_at, id
                """, (rs, rowNum) -> new ContentReference(
                rs.getLong("id"), rs.getString("file_name"), rs.getString("content_type")), contentId);
    }

    private record LearningContentRow(
            long objectiveId, String objectiveDescription,
            long topicId, String topicTitle, String subjectName, String progressStatus) {
    }

    private record ObjectiveCompletion(long id, String description) {
    }

    public record LearningContentResponse(
            long learningObjectiveId, String objectiveDescription,
            long topicId, String topicTitle, String subjectName, boolean completed,
            List<ContentSection> sections, Long previousObjectiveId, Long nextObjectiveId,
            Long practiceQuizId) {
    }

    public record ContentSection(
            long id, String contentType, String title, String body, String mediaUrl, JsonNode interactiveData,
            List<ContentReference> references) {
    }

    public record ContentReference(long id, String fileName, String contentType) { }
    public record ContentReferenceDownload(long id, String fileName, String contentType, byte[] data) { }
    public record CompletionResponse(long learningObjectiveId, String status, boolean completed) {
    }
}
