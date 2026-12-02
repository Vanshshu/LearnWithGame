package edu.rural.learning.api;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import edu.rural.learning.config.AuthenticatedUser;
import edu.rural.learning.service.StudentQuizService;
import edu.rural.learning.service.StudentQuizService.QuizAttemptResponse;
import edu.rural.learning.service.StudentQuizService.QuizDetails;
import edu.rural.learning.service.StudentQuizService.QuizResultResponse;
import edu.rural.learning.service.StudentQuizService.SubmitQuizRequest;

@RestController
@RequestMapping("/api/student")
@PreAuthorize("hasRole('STUDENT')")
public class StudentQuizController {

    private final StudentQuizService quizService;

    public StudentQuizController(StudentQuizService quizService) {
        this.quizService = quizService;
    }

    @GetMapping("/quizzes/{quizId}")
    public QuizDetails getQuiz(@PathVariable long quizId) {
        return quizService.getQuiz(quizId);
    }

    @PostMapping("/quizzes/{quizId}/attempts")
    public QuizAttemptResponse startAttempt(
            @PathVariable long quizId, @AuthenticationPrincipal AuthenticatedUser principal) {
        return quizService.startAttempt(quizId, principal.getId());
    }

    @PostMapping("/quiz-attempts/{attemptId}/submit")
    public QuizResultResponse submitAttempt(
            @PathVariable long attemptId,
            @RequestBody SubmitQuizRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return quizService.submitAttempt(attemptId, principal.getId(), request);
    }

    @GetMapping("/quiz-attempts/{attemptId}")
    public QuizResultResponse getAttemptResult(
            @PathVariable long attemptId, @AuthenticationPrincipal AuthenticatedUser principal) {
        return quizService.getResult(attemptId, principal.getId());
    }
}
