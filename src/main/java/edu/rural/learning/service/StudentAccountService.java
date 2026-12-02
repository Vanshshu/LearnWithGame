package edu.rural.learning.service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import edu.rural.learning.auth.AuthException;
import edu.rural.learning.domain.User;
import edu.rural.learning.repository.UserRepository;

@Service
@Transactional(readOnly = true)
public class StudentAccountService {

    private static final Set<String> LANGUAGES = Set.of("en", "hi", "or");
    private static final int XP_PER_LEVEL = 500;

    private final JdbcTemplate jdbc;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public StudentAccountService(
            JdbcTemplate jdbc, UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public StudentProfile getProfile(long userId) {
        return jdbc.query("""
                SELECT u.id, u.username, u.email, p.display_name, p.preferred_language, p.coins,
                       COALESCE((SELECT SUM(x.amount) FROM xp_transactions x WHERE x.user_id = u.id), 0) AS xp,
                       COALESCE((SELECT current_days FROM streaks WHERE user_id = u.id), 0) AS current_streak
                FROM users u JOIN profiles p ON p.user_id = u.id
                WHERE u.id = ? AND u.role = 'STUDENT'
                """, (rs, row) -> {
            long xp = rs.getLong("xp");
            return new StudentProfile(rs.getLong("id"), rs.getString("username"), rs.getString("email"),
                    rs.getString("display_name"), rs.getString("preferred_language"), xp,
                    (int) (xp / XP_PER_LEVEL + 1), rs.getInt("coins"), rs.getInt("current_streak"));
        }, userId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Student profile not found"));
    }

    @Transactional
    public StudentProfile updateProfile(long userId, String displayName) {
        int updated = jdbc.update("""
                UPDATE profiles SET display_name = ? WHERE user_id = ?
                """, displayName.trim(), userId);
        if (updated != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Student profile not found");
        }
        return getProfile(userId);
    }

    @Transactional
    public StudentProfile updateLanguage(long userId, String language) {
        if (!LANGUAGES.contains(language)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose English, Hindi, or Odia");
        }
        int updated = jdbc.update("""
                UPDATE profiles SET preferred_language = ? WHERE user_id = ?
                """, language, userId);
        if (updated != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Student profile not found");
        }
        return getProfile(userId);
    }

    @Transactional
    public void updatePassword(long userId, String sessionId, String currentPassword, String newPassword) {
        User user = userRepository.findById(userId)
                .filter(account -> account.getRole() == edu.rural.learning.domain.Role.STUDENT)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Student account not found"));
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new AuthException("Current password is incorrect");
        }
        int passwordBytes = newPassword.getBytes(StandardCharsets.UTF_8).length;
        if (passwordBytes < 10 || passwordBytes > 72) {
            throw new AuthException("Password must be between 10 and 72 UTF-8 bytes");
        }
        user.changePasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        if (sessionId == null) {
            jdbc.update("""
                    UPDATE auth_sessions SET revoked_at = ?
                    WHERE user_id = ? AND revoked_at IS NULL
                    """, LocalDateTime.now(ZoneOffset.UTC), userId);
        } else {
            jdbc.update("""
                    UPDATE auth_sessions SET revoked_at = ?
                    WHERE user_id = ? AND jti <> ? AND revoked_at IS NULL
                    """, LocalDateTime.now(ZoneOffset.UTC), userId, sessionId);
        }
    }

    public record StudentProfile(
            long id, String username, String email, String displayName, String preferredLanguage,
            long xp, int level, int coins, int currentStreak) { }
}
