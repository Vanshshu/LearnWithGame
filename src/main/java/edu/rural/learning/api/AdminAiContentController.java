package edu.rural.learning.api;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import edu.rural.learning.config.AuthenticatedUser;
import edu.rural.learning.service.AdminAiContentService;
import edu.rural.learning.service.AdminAiContentService.GenerationResponse;
import edu.rural.learning.service.AiContentReviewStore.ReviewView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/admin/ai-content")
@PreAuthorize("hasRole('ADMIN')")
public class AdminAiContentController {

    private final AdminAiContentService aiContentService;

    public AdminAiContentController(AdminAiContentService aiContentService) {
        this.aiContentService = aiContentService;
    }

    @PostMapping("/lessons")
    public GenerationResponse generateLesson(
            @Valid @RequestBody GenerateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return aiContentService.generateLesson(principal.getId(), request.objectiveId());
    }

    @PostMapping("/quizzes")
    public GenerationResponse generateQuiz(
            @Valid @RequestBody GenerateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return aiContentService.generateQuiz(principal.getId(), request.objectiveId());
    }

    @GetMapping("/reviews")
    public List<ReviewView> getReviews(@RequestParam(defaultValue = "PENDING") String status) {
        return aiContentService.getReviews(status);
    }

    @PostMapping("/reviews/{reviewId}/approve")
    public ResponseEntity<Void> approve(
            @PathVariable long reviewId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        aiContentService.approve(principal.getId(), reviewId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reviews/{reviewId}/reject")
    public ResponseEntity<Void> reject(
            @PathVariable long reviewId,
            @Valid @RequestBody ReviewDecisionRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        aiContentService.reject(principal.getId(), reviewId, request.note());
        return ResponseEntity.noContent().build();
    }

    public record GenerateRequest(@NotNull @Positive Long objectiveId) {
    }

    public record ReviewDecisionRequest(@Size(max = 1000) String note) {
    }
}
