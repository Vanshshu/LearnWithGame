package edu.rural.learning.repository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import edu.rural.learning.domain.AuthSession;

public interface AuthSessionRepository extends JpaRepository<AuthSession, String> {

    Optional<AuthSession> findByJtiAndExpiresAtAfterAndRevokedAtIsNull(String jti, LocalDateTime now);

    List<AuthSession> findAllByUserIdAndRevokedAtIsNull(Long userId);
}
