package edu.rural.learning.service;

import java.util.List;

import org.springframework.stereotype.Service;

import edu.rural.learning.ai.AiContentModels.Generation;
import edu.rural.learning.ai.AiContentModels.GeneratedLesson;
import edu.rural.learning.ai.AiContentModels.GeneratedQuiz;
import edu.rural.learning.ai.AiContentModels.LearningScope;
import edu.rural.learning.service.AiContentReviewStore.ReviewView;

@Service
public class AdminAiContentService {

    private final AiLearningScopeService scopeService;
    private final AiService aiService;
    private final AiContentReviewStore reviewStore;

    public AdminAiContentService(
            AiLearningScopeService scopeService, AiService aiService, AiContentReviewStore reviewStore) {
        this.scopeService = scopeService;
        this.aiService = aiService;
        this.reviewStore = reviewStore;
    }

    public GenerationResponse generateLesson(long adminId, long objectiveId) {
        LearningScope scope = scopeService.loadPublishedObjective(objectiveId);
        Generation<GeneratedLesson> generation = aiService.generateLesson(adminId, scope);
        Long reviewId = generation.available()
                ? reviewStore.saveLesson(adminId, scope, generation.content()) : null;
        return new GenerationResponse(
                reviewId, "LESSON", generation.available() ? "PENDING" : "FALLBACK",
                generation.available(), generation.content(), generation.fallbackMessage());
    }

    public GenerationResponse generateQuiz(long adminId, long objectiveId) {
        LearningScope scope = scopeService.loadPublishedObjective(objectiveId);
        Generation<GeneratedQuiz> generation = aiService.generateQuiz(adminId, scope, "Create a practice quiz.");
        Long reviewId = generation.available()
                ? reviewStore.saveQuiz(adminId, scope, generation.content()) : null;
        return new GenerationResponse(
                reviewId, "QUIZ", generation.available() ? "PENDING" : "FALLBACK",
                generation.available(), generation.content(), generation.fallbackMessage());
    }

    public List<ReviewView> getReviews(String status) {
        return reviewStore.listReviews(status);
    }

    public void approve(long adminId, long reviewId) {
        reviewStore.decide(adminId, reviewId, true, null);
    }

    public void reject(long adminId, long reviewId, String note) {
        reviewStore.decide(adminId, reviewId, false, note);
    }

    public record GenerationResponse(
            Long reviewId, String contentKind, String status, boolean available,
            Object content, String fallbackMessage) {
    }
}
