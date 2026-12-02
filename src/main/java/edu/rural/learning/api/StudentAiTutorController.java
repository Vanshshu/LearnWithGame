package edu.rural.learning.api;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import edu.rural.learning.config.AuthenticatedUser;
import edu.rural.learning.service.AiTutorService;
import edu.rural.learning.service.AiTutorService.TutorRequest;
import edu.rural.learning.service.AiTutorService.TutorResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/student/ai-tutor")
@PreAuthorize("hasRole('STUDENT')")
public class StudentAiTutorController {

    private final AiTutorService aiTutorService;

    public StudentAiTutorController(AiTutorService aiTutorService) {
        this.aiTutorService = aiTutorService;
    }

    @PostMapping("/ask")
    public TutorResponse ask(
            @Valid @RequestBody TutorRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return aiTutorService.ask(principal.getId(), request);
    }
}
