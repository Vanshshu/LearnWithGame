package edu.rural.learning.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import edu.rural.learning.auth.dto.AuthenticatedResponse;
import edu.rural.learning.auth.dto.ForgotPasswordRequest;
import edu.rural.learning.auth.dto.LoginRequest;
import edu.rural.learning.auth.dto.MessageResponse;
import edu.rural.learning.auth.dto.ResetPasswordRequest;
import edu.rural.learning.auth.dto.SignupRequest;
import edu.rural.learning.config.AuthenticatedUser;
import edu.rural.learning.domain.User;
import edu.rural.learning.repository.UserRepository;
import jakarta.validation.Valid;

@Validated
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final UserRepository userRepository;

    public AuthController(AuthService authService, UserRepository userRepository) {
        this.authService = authService;
        this.userRepository = userRepository;
    }

    @PostMapping("/signup")
    public ResponseEntity<AuthenticatedResponse> signup(@Valid @RequestBody SignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.signup(request));
    }

    @PostMapping("/login")
    public AuthenticatedResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal AuthenticatedUser user) {
        authService.logout(user);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<MessageResponse> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.requestPasswordReset(request);
        return ResponseEntity.accepted().body(new MessageResponse(authService.getResetAcceptedMessage()));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public AuthenticatedResponse.UserResponse me(@AuthenticationPrincipal AuthenticatedUser principal) {
        User user = userRepository.findById(principal.getId()).orElseThrow();
        return new AuthenticatedResponse.UserResponse(user.getId(), user.getUsername(), user.getEmail(), user.getRole());
    }
}
