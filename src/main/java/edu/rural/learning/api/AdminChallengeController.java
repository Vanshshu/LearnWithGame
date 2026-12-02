package edu.rural.learning.api;

import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import edu.rural.learning.service.AdminConsoleService;
import edu.rural.learning.service.AdminConsoleService.ChallengeInput;
import edu.rural.learning.service.AdminConsoleService.ChallengeView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

@RestController
@RequestMapping("/api/admin/challenges")
@PreAuthorize("hasRole('ADMIN')")
public class AdminChallengeController {

    private final AdminConsoleService adminConsoleService;

    public AdminChallengeController(AdminConsoleService adminConsoleService) {
        this.adminConsoleService = adminConsoleService;
    }

    @GetMapping
    public List<ChallengeView> getChallenges() {
        return adminConsoleService.getChallenges();
    }

    @PostMapping
    public ResponseEntity<ChallengeCreatedResponse> createChallenge(
            @Valid @RequestBody CreateChallengeRequest request) {
        ChallengeView challenge = adminConsoleService.createChallenge(challengeInput(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(
                new ChallengeCreatedResponse(challenge.id(), challenge.rewardXp(), challenge.rewardCoins()));
    }

    @PutMapping("/{id}")
    public ChallengeView updateChallenge(
            @PathVariable @Positive long id, @Valid @RequestBody CreateChallengeRequest request) {
        return adminConsoleService.updateChallenge(id, challengeInput(request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteChallenge(@PathVariable @Positive long id) {
        adminConsoleService.deleteChallenge(id);
        return ResponseEntity.noContent().build();
    }

    private ChallengeInput challengeInput(CreateChallengeRequest request) {
        return new ChallengeInput(request.studentId(), request.title(), request.description(),
                request.challengeType(), request.targetValue(),
                request.rewardXp() == null ? 50 : request.rewardXp(),
                request.rewardCoins() == null ? 0 : request.rewardCoins(),
                request.periodType() == null ? "ONE_TIME" : request.periodType(),
                request.startsAt(), request.endsAt());
    }

    public record CreateChallengeRequest(
            @NotNull @Positive Long studentId,
            @NotBlank @Size(max = 180) String title,
            @Size(max = 2000) String description,
            @NotBlank @Pattern(regexp = "LESSONS_COMPLETED|QUIZZES_COMPLETED|PERFECT_QUIZZES|DAILY_LOGINS")
            String challengeType,
            @Min(1) int targetValue,
            @Min(1) Integer rewardXp,
            @Min(0) Integer rewardCoins,
            @Pattern(regexp = "DAILY|WEEKLY|MONTHLY|ONE_TIME") String periodType,
            @NotNull Instant startsAt,
            @NotNull Instant endsAt) {
    }

    public record ChallengeCreatedResponse(long id, int rewardXp, int rewardCoins) {
    }
}
