package edu.rural.learning.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import edu.rural.learning.ai.AiContentModels.ExamplesContent;
import edu.rural.learning.ai.AiContentModels.Generation;
import edu.rural.learning.ai.AiContentModels.LearningScope;
import edu.rural.learning.ai.AiContentModels.RecommendationContent;

@Service
public class AiTutorService {

    private final AiLearningScopeService scopeService;
    private final AiService aiService;
    private final JdbcTemplate jdbcTemplate;

    public AiTutorService(
            AiLearningScopeService scopeService, AiService aiService,
            JdbcTemplate jdbcTemplate) {
        this.scopeService = scopeService;
        this.aiService = aiService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public TutorResponse ask(long userId, TutorRequest request) {
        LearningScope scope = scopeService.loadPublishedObjective(request.objectiveId());
        if (request.topicId() != null && request.topicId() != scope.topicId()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Learning objective not found in this topic");
        }

        return switch (request.action()) {
            case EXPLANATION -> response(scope, request.action(),
                    aiService.generateExplanation(userId, scope, request.question()));
            case EXAMPLES -> response(scope, request.action(),
                    aiService.generateExamples(userId, scope, request.question()));
            case HINT -> response(scope, request.action(),
                    aiService.generateHint(userId, scope, request.question()));
            case INCORRECT_ANSWER_BREAKDOWN -> response(scope, request.action(),
                    aiService.generateExplanation(userId, scope, loadIncorrectAnswerContext(
                            userId, scope, request.quizAttemptId(), request.questionId())));
            case EXTRA_PRACTICE -> response(scope, request.action(),
                    aiService.generateExamples(userId, scope,
                            "Create short unsolved practice activities for this objective. Do not include answers. "
                                    + safeQuestion(request.question())));
            case SUMMARY -> response(scope, request.action(),
                    aiService.generateSummary(userId, scope, request.question()));
            case REVISION -> response(scope, request.action(),
                    aiService.generateRevisionContent(userId, scope, request.question()));
            case RECOMMENDATION -> response(scope, request.action(),
                    aiService.generateRecommendation(userId, scope, request.question()));
        };
    }

    private String loadIncorrectAnswerContext(
            long userId, LearningScope scope, Long attemptId, Long questionId) {
        if (attemptId == null || questionId == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A submitted quiz attempt and question are required");
        }
        IncorrectAnswer answer = jdbcTemplate.query("""
                SELECT q.prompt, aa.submitted_answer, q.correct_answer_json, q.explanation, aa.is_correct
                FROM quiz_attempts qa
                JOIN quizzes quiz ON quiz.id = qa.quiz_id
                JOIN topics t ON t.id = quiz.topic_id
                JOIN questions q ON q.quiz_id = quiz.id
                JOIN quiz_attempt_answers aa ON aa.attempt_id = qa.id AND aa.question_id = q.id
                WHERE qa.id = ? AND qa.user_id = ? AND qa.status = 'COMPLETED'
                  AND q.id = ? AND t.id = ?
                """, (rs, rowNum) -> new IncorrectAnswer(
                rs.getString("prompt"), rs.getString("submitted_answer"),
                rs.getString("correct_answer_json"), rs.getString("explanation"),
                rs.getBoolean("is_correct")), attemptId, userId, questionId, scope.topicId())
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Submitted answer not found for this topic"));
        if (answer.correct()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only an incorrect submitted answer can be reviewed");
        }
        return "Explain this submitted answer after the quiz was graded. Question: " + answer.prompt()
                + ". Student answer: " + answer.submittedAnswer()
                + ". Correct answer: " + answer.correctAnswerJson()
                + ". Existing explanation: " + (answer.explanation() == null ? "" : answer.explanation());
    }

    private TutorResponse response(LearningScope scope, TutorAction action, Generation<?> generation) {
        return new TutorResponse(scope.subjectName(), scope.topicId(), scope.topicTitle(), scope.difficulty(),
                scope.objectiveId(), scope.objectiveCode(), action.name(), generation.content(),
                generation.available(), generation.fallbackMessage());
    }

    private String safeQuestion(String question) {
        return question == null || question.isBlank() ? "" : question.substring(0, Math.min(1000, question.length()));
    }

    public enum TutorAction {
        EXPLANATION,
        EXAMPLES,
        HINT,
        INCORRECT_ANSWER_BREAKDOWN,
        EXTRA_PRACTICE,
        SUMMARY,
        REVISION,
        RECOMMENDATION
    }

    public record TutorRequest(
            @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Positive Long objectiveId,
            @jakarta.validation.constraints.Positive Long topicId,
            @jakarta.validation.constraints.NotNull TutorAction action,
            @jakarta.validation.constraints.Size(max = 1000) String question,
            @jakarta.validation.constraints.Positive Long quizAttemptId,
            @jakarta.validation.constraints.Positive Long questionId) {
    }

    public record TutorResponse(
            String subjectName, long topicId, String topicTitle, String difficulty,
            long objectiveId, String objectiveCode, String action, Object content,
            boolean available, String fallbackMessage) {
    }

    private record IncorrectAnswer(
            String prompt, String submittedAnswer, String correctAnswerJson,
            String explanation, boolean correct) {
    }
}
