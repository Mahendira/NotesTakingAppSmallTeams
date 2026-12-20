package com.smallteams.notes.user;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Authenticated user profile")
public record UserResponse(
        @Schema(example = "550e8400-e29b-41d4-a716-446655440000") UUID id,
        @Schema(example = "alice@smallteam.dev") String email,
        @Schema(example = "Alice Chen") String displayName,
        @Schema(example = "LOCAL") AuthProvider authProvider,
        @Schema(example = "true") boolean emailVerified,
        @Schema(nullable = true, example = "660e8400-e29b-41d4-a716-446655440000") UUID teamId,
        @Schema(nullable = true, example = "Platform Engineering") String teamName,
        @Schema(example = "2026-12-20T12:00:00Z") Instant createdAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getAuthProvider(),
                user.isEmailVerified(),
                user.getTeam() != null ? user.getTeam().getId() : null,
                user.getTeam() != null ? user.getTeam().getName() : null,
                user.getCreatedAt());
    }
}
