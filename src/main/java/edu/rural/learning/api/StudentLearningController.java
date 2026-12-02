package edu.rural.learning.api;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import edu.rural.learning.config.AuthenticatedUser;
import edu.rural.learning.service.StudentLearningService;
import edu.rural.learning.service.StudentLearningService.DashboardResponse;
import edu.rural.learning.service.StudentLearningService.SubjectResponse;
import edu.rural.learning.service.StudentLearningService.SubjectDetailResponse;
import edu.rural.learning.service.StudentLearningService.TopicDetailResponse;

import java.util.List;

@RestController
@RequestMapping("/api/student")
@PreAuthorize("hasRole('STUDENT')")
public class StudentLearningController {

    private final StudentLearningService learningService;

    public StudentLearningController(StudentLearningService learningService) {
        this.learningService = learningService;
    }

    @GetMapping("/subjects")
    public List<SubjectResponse> getSubjects(@AuthenticationPrincipal AuthenticatedUser principal) {
        return learningService.getSubjects(principal.getId());
    }

    @GetMapping("/subjects/{subjectId}")
    public SubjectDetailResponse getSubject(
            @PathVariable long subjectId, @AuthenticationPrincipal AuthenticatedUser principal) {
        return learningService.getSubject(subjectId, principal.getId());
    }

    @GetMapping("/topics/{topicId}")
    public TopicDetailResponse getTopic(
            @PathVariable long topicId, @AuthenticationPrincipal AuthenticatedUser principal) {
        return learningService.getTopic(topicId, principal.getId());
    }

    @GetMapping("/dashboard")
    public DashboardResponse getDashboard(@AuthenticationPrincipal AuthenticatedUser principal) {
        return learningService.getDashboard(principal.getId(), principal.getUsername());
    }
}
