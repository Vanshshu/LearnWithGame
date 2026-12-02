package edu.rural.learning.api;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import edu.rural.learning.config.AuthenticatedUser;
import edu.rural.learning.service.StudentAccountService;
import edu.rural.learning.service.StudentAccountService.StudentProfile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Validated
@RestController
@RequestMapping("/api/student")
@PreAuthorize("hasRole('STUDENT')")
public class StudentAccountController {

    private final StudentAccountService accountService;

    public StudentAccountController(StudentAccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/profile")
    public StudentProfile getProfile(@AuthenticationPrincipal AuthenticatedUser principal) {
        return accountService.getProfile(principal.getId());
    }

    @PutMapping("/profile")
    public StudentProfile updateProfile(
            @Valid @RequestBody ProfileRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return accountService.updateProfile(principal.getId(), request.displayName());
    }

    @PutMapping("/settings/language")
    public StudentProfile updateLanguage(
            @Valid @RequestBody LanguageRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return accountService.updateLanguage(principal.getId(), request.language());
    }

    @PutMapping("/settings/password")
    public ResponseEntity<Void> updatePassword(
            @Valid @RequestBody PasswordRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        accountService.updatePassword(principal.getId(), principal.getSessionId(),
                request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    public record ProfileRequest(@NotBlank @Size(max = 120) String displayName) { }
    public record LanguageRequest(@NotBlank @Pattern(regexp = "en|hi|or") String language) { }
    public record PasswordRequest(
            @NotBlank @Size(min = 10, max = 72) String currentPassword,
            @NotBlank @Size(min = 10, max = 72) String newPassword) { }
}
