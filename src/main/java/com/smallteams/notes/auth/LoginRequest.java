package com.smallteams.notes.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "Local login credentials")
public record LoginRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Schema(example = "alice@smallteam.dev")
        String email,

        @NotBlank(message = "Password is required")
        @Schema(example = "StrongPass!2026")
        String password
) {
}
