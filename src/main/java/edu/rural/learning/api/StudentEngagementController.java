package edu.rural.learning.api;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import edu.rural.learning.config.AuthenticatedUser;
import edu.rural.learning.service.StudentEngagementService;
import edu.rural.learning.service.StudentEngagementService.AchievementView;
import edu.rural.learning.service.StudentEngagementService.ChallengeView;
import edu.rural.learning.service.StudentEngagementService.NotificationView;
import edu.rural.learning.service.StudentEngagementService.ProgressOverview;
import edu.rural.learning.service.StudentEngagementService.RecommendationView;

@RestController
@RequestMapping("/api/student/engagement")
@PreAuthorize("hasRole('STUDENT')")
public class StudentEngagementController {

    private final StudentEngagementService engagementService;

    public StudentEngagementController(StudentEngagementService engagementService) {
        this.engagementService = engagementService;
    }

    @GetMapping("/progress")
    public ProgressOverview getProgress(@AuthenticationPrincipal AuthenticatedUser principal) {
        return engagementService.getProgress(principal.getId());
    }

    @GetMapping("/achievements")
    public List<AchievementView> getAchievements(@AuthenticationPrincipal AuthenticatedUser principal) {
        return engagementService.getAchievements(principal.getId());
    }

    @GetMapping("/challenges")
    public List<ChallengeView> getChallenges(@AuthenticationPrincipal AuthenticatedUser principal) {
        return engagementService.getChallenges(principal.getId());
    }

    @GetMapping("/recommendations")
    public List<RecommendationView> getRecommendations(@AuthenticationPrincipal AuthenticatedUser principal) {
        return engagementService.getRecommendations(principal.getId());
    }

    @GetMapping("/notifications")
    public List<NotificationView> getNotifications(@AuthenticationPrincipal AuthenticatedUser principal) {
        return engagementService.getNotifications(principal.getId());
    }

    @PatchMapping("/notifications/{notificationId}/read")
    public ResponseEntity<Void> markNotificationRead(
            @PathVariable long notificationId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        engagementService.markNotificationRead(principal.getId(), notificationId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/notifications/read")
    public int markAllNotificationsRead(@AuthenticationPrincipal AuthenticatedUser principal) {
        return engagementService.markAllNotificationsRead(principal.getId());
    }
}
