package com.smallteams.notes.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Local user registration payload")
public record RegisterRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 255, message = "Email must be at most 255 characters")
        @Schema(example = "alice@smallteam.dev")
        String email,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 128, message = "Password must be between 8 and 128 characters")
        @Schema(example = "StrongPass!2026")
        String password,

        @NotBlank(message = "Display name is required")
        @Size(max = 120, message = "Display name must be at most 120 characters")
        @Schema(example = "Alice Chen")
        String displayName,

        @Size(max = 100, message = "Team name must be at most 100 characters")
        @Schema(nullable = true, example = "Platform Engineering")
        String teamName
) {
}
