package edu.rural.learning.api;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import edu.rural.learning.config.AuthenticatedUser;
import edu.rural.learning.repository.ProgressRepository;

@RestController
@RequestMapping("/api/student/progress")
public class StudentProgressController {

    private final ProgressRepository progressRepository;

    public StudentProgressController(ProgressRepository progressRepository) {
        this.progressRepository = progressRepository;
    }

    @GetMapping
    public List<ProgressResponse> getMyProgress(@AuthenticationPrincipal AuthenticatedUser principal) {
        return progressRepository.findAllByUserIdOrderById(principal.getId()).stream()
                .map(progress -> new ProgressResponse(
                        progress.getLearningObjectiveId(), progress.getMasteryScore(), progress.getStatus()))
                .toList();
    }

    public record ProgressResponse(Long learningObjectiveId, BigDecimal masteryScore, String status) {
    }
}
