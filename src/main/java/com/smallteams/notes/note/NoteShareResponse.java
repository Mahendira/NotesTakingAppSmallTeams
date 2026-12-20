package com.smallteams.notes.note;

import com.smallteams.notes.user.User;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Per-user note share grant")
public record NoteShareResponse(
        @Schema(example = "660e8400-e29b-41d4-a716-446655440000") UUID userId,
        @Schema(example = "teammate@team.dev") String email,
        @Schema(example = "Bob Teammate") String displayName,
        @Schema(example = "READ") SharePermission permission,
        @Schema(example = "2026-12-20T12:10:00Z") Instant createdAt
) {
    public static NoteShareResponse from(NoteShare share, User user) {
        return new NoteShareResponse(
                share.getSharedWithUserId(),
                user.getEmail(),
                user.getDisplayName(),
                share.getPermission(),
                share.getCreatedAt());
    }
}
