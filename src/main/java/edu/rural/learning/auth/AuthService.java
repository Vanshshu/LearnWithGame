package edu.rural.learning.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import edu.rural.learning.auth.dto.AuthenticatedResponse;
import edu.rural.learning.auth.dto.ForgotPasswordRequest;
import edu.rural.learning.auth.dto.LoginRequest;
import edu.rural.learning.auth.dto.ResetPasswordRequest;
import edu.rural.learning.auth.dto.SignupRequest;
import edu.rural.learning.config.AuthenticatedUser;
import edu.rural.learning.domain.AuthSession;
import edu.rural.learning.domain.PasswordResetToken;
import edu.rural.learning.domain.Profile;
import edu.rural.learning.domain.Role;
import edu.rural.learning.domain.Streak;
import edu.rural.learning.domain.User;
import edu.rural.learning.repository.AuthSessionRepository;
import edu.rural.learning.repository.PasswordResetTokenRepository;
import edu.rural.learning.repository.ProfileRepository;
import edu.rural.learning.repository.StreakRepository;
import edu.rural.learning.repository.UserRepository;
import edu.rural.learning.service.GamificationService;
import edu.rural.learning.auth.JwtService.IssuedToken;

@Service
public class AuthService {

    private static final Logger logger = LoggerFactory.getLogger(AuthService.class);
    private static final String RESET_ACCEPTED_MESSAGE =
            "If an account exists for that email, password reset instructions will be sent.";

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final StreakRepository streakRepository;
    private final AuthSessionRepository authSessionRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    private final JavaMailSender mailSender;
    private final JdbcTemplate jdbcTemplate;
    private final GamificationService gamificationService;
    private final Duration resetExpiration;
    private final String resetUrl;
    private final String fromAddress;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(
            UserRepository userRepository,
            ProfileRepository profileRepository,
            StreakRepository streakRepository,
            AuthSessionRepository authSessionRepository,
            PasswordResetTokenRepository resetTokenRepository,
            AuthenticationManager authenticationManager,
            JwtService jwtService,
            org.springframework.security.crypto.password.PasswordEncoder passwordEncoder,
            JavaMailSender mailSender,
            JdbcTemplate jdbcTemplate,
            GamificationService gamificationService,
            @Value("${app.auth.password-reset.expiration}") Duration resetExpiration,
            @Value("${app.auth.password-reset.url}") String resetUrl,
            @Value("${app.auth.password-reset.from}") String fromAddress) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.streakRepository = streakRepository;
        this.authSessionRepository = authSessionRepository;
        this.resetTokenRepository = resetTokenRepository;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.mailSender = mailSender;
        this.jdbcTemplate = jdbcTemplate;
        this.gamificationService = gamificationService;
        this.resetExpiration = resetExpiration;
        this.resetUrl = resetUrl;
        this.fromAddress = fromAddress;
    }

    @Transactional
    public AuthenticatedResponse signup(SignupRequest request) {
        String username = request.username().trim();
        String email = request.email().trim().toLowerCase(java.util.Locale.ROOT);
        if (userRepository.existsByUsernameIgnoreCase(username)
                || userRepository.existsByEmailIgnoreCase(username)) {
            throw new DuplicateAccountException("Username is already registered");
        }
        if (userRepository.existsByEmailIgnoreCase(email)
                || userRepository.existsByUsernameIgnoreCase(email)) {
            throw new DuplicateAccountException("Email is already registered");
        }
        ensureBcryptCompatible(request.password());

        User user = userRepository.save(User.create(
                username, email, passwordEncoder.encode(request.password()), Role.STUDENT));
        profileRepository.save(Profile.create(user, request.displayName().trim()));
        streakRepository.save(Streak.initialize(user.getId()));
        jdbcTemplate.update(
                "INSERT INTO progress (user_id, learning_objective_id, mastery_score, status) "
                        + "SELECT ?, id, 0.00, 'NOT_STARTED' FROM learning_objectives",
                user.getId());

        return createAuthenticatedResponse(AuthenticatedUser.from(user));
    }

    @Transactional
    public AuthenticatedResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.identifier().trim(), request.password()));
        AuthenticatedUser principal = (AuthenticatedUser) authentication.getPrincipal();
        if (principal.getAuthorities().stream().anyMatch(authority -> "ROLE_STUDENT".equals(authority.getAuthority()))) {
            gamificationService.recordDailyLogin(principal.getId());
        }
        return createAuthenticatedResponse(principal);
    }

    @Transactional
    public void logout(AuthenticatedUser principal) {
        if (principal.getSessionId() == null) {
            return;
        }
        authSessionRepository.findById(principal.getSessionId())
                .filter(session -> session.getUserId().equals(principal.getId()))
                .ifPresent(session -> {
                    session.revoke(LocalDateTime.now(ZoneOffset.UTC));
                    authSessionRepository.save(session);
                });
    }

    @Transactional
    public void requestPasswordReset(ForgotPasswordRequest request) {
        String email = request.email().trim().toLowerCase(java.util.Locale.ROOT);
        userRepository.findByEmail(email).ifPresent(user -> {
            String rawToken = newResetToken();
            LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
            resetTokenRepository.findAllByUserIdAndUsedAtIsNull(user.getId())
                    .forEach(token -> token.markUsed(now));
            resetTokenRepository.save(PasswordResetToken.create(
                    user.getId(), sha256(rawToken), now.plus(resetExpiration)));
            try {
                sendResetEmail(user.getEmail(), rawToken);
            } catch (MailException exception) {
                logger.error("Password reset email delivery failed", exception);
            }
        });
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        ensureBcryptCompatible(request.newPassword());
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PasswordResetToken resetToken = resetTokenRepository
                .findByTokenHashAndExpiresAtAfterAndUsedAtIsNull(sha256(request.token()), now)
                .orElseThrow(() -> new AuthException("Password reset token is invalid or expired"));
        User user = userRepository.findById(resetToken.getUserId())
                .orElseThrow(() -> new AuthException("Password reset token is invalid or expired"));
        resetToken.markUsed(now);
        user.changePasswordHash(passwordEncoder.encode(request.newPassword()));
        authSessionRepository.findAllByUserIdAndRevokedAtIsNull(user.getId()).forEach(session -> session.revoke(now));
    }

    private AuthenticatedResponse createAuthenticatedResponse(AuthenticatedUser user) {
        java.time.Instant issuedAt = java.time.Instant.now();
        IssuedToken token = jwtService.issue(user, issuedAt);
        authSessionRepository.save(AuthSession.create(
                token.sessionId(), user.getId(), LocalDateTime.ofInstant(token.expiresAt(), ZoneOffset.UTC)));
        return new AuthenticatedResponse(
                token.value(),
                "Bearer",
                token.expiresAt(),
                new AuthenticatedResponse.UserResponse(user.getId(), user.getUsername(),
                        userRepository.findById(user.getId()).orElseThrow().getEmail(), user.getRole()));
    }

    private void sendResetEmail(String email, String rawToken) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(email);
        message.setSubject("Password reset");
        message.setText("Use this link to reset your password. This link expires soon:\n"
                + resetUrl + "?token=" + UriUtils.encodeQueryParam(rawToken, StandardCharsets.UTF_8));
        mailSender.send(message);
    }

    private String newResetToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private void ensureBcryptCompatible(String password) {
        if (!StringUtils.hasText(password)
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new AuthException("Password must be between 10 and 72 UTF-8 bytes");
        }
    }

    public String getResetAcceptedMessage() {
        return RESET_ACCEPTED_MESSAGE;
    }

    public static class DuplicateAccountException extends RuntimeException {
        public DuplicateAccountException(String message) {
            super(message);
        }
    }
}
