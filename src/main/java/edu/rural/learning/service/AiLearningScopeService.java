package edu.rural.learning.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import edu.rural.learning.ai.AiContentModels.LearningScope;

@Service
public class AiLearningScopeService {

    private final JdbcTemplate jdbcTemplate;

    public AiLearningScopeService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public LearningScope loadPublishedObjective(long objectiveId) {
        return jdbcTemplate.query("""
                SELECT s.id AS subject_id, s.name AS subject_name,
                       t.id AS topic_id, t.title AS topic_title,
                       lo.id AS objective_id, lo.code AS objective_code,
                       lo.description AS objective_description, lo.difficulty
                FROM learning_objectives lo
                JOIN topics t ON t.id = lo.topic_id
                JOIN subjects s ON s.id = t.subject_id
                WHERE lo.id = ? AND lo.status = 'PUBLISHED' AND t.status = 'PUBLISHED'
                """, (rs, rowNum) -> new LearningScope(
                rs.getLong("subject_id"), rs.getString("subject_name"),
                rs.getLong("topic_id"), rs.getString("topic_title"),
                rs.getString("difficulty"), rs.getLong("objective_id"),
                rs.getString("objective_code"), rs.getString("objective_description")), objectiveId)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Approved learning objective not found"));
    }
}
