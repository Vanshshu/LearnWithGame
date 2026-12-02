package edu.rural.learning.auth.dto;

import java.time.Instant;

import edu.rural.learning.domain.Role;

public record AuthenticatedResponse(
        String accessToken,
        String tokenType,
        Instant expiresAt,
        UserResponse user) {

    public record UserResponse(Long id, String username, String email, Role role) {
    }
}
