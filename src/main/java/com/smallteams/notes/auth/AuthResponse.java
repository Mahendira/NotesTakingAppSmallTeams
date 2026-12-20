package com.smallteams.notes.auth;

import com.smallteams.notes.user.UserResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Authentication response containing a signed JWT access token")
public record AuthResponse(
        @Schema(example = "eyJhbGciOiJIUzI1NiJ9...") String accessToken,
        @Schema(example = "Bearer") String tokenType,
        @Schema(example = "1800") long expiresInSeconds,
        UserResponse user
) {
    public static AuthResponse bearer(String token, long expiresInSeconds, UserResponse user) {
        return new AuthResponse(token, "Bearer", expiresInSeconds, user);
    }
}
