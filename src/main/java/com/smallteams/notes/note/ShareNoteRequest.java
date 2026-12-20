package com.smallteams.notes.note;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import java.util.UUID;

@Schema(description = "Request payload to share a note with a specific user by email or userId")
public record ShareNoteRequest(
        @Schema(description = "Target user ID (optional if email is provided)", nullable = true)
        UUID userId,

        @Email(message = "Must be a valid email address")
        @Schema(description = "Target user email (optional if userId is provided)", example = "teammate@team.dev", nullable = true)
        String email,

        @Schema(description = "Permission to grant: READ (default) or EDIT", example = "READ", nullable = true)
        SharePermission permission
) {
}
