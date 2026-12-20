package com.smallteams.notes.note;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Note representation with visibility and caller access level")
public record NoteResponse(
        @Schema(example = "770e8400-e29b-41d4-a716-446655440000") UUID id,
        @Schema(example = "Sprint 14 Planning Notes") String title,
        @Schema(example = "Finalize H2 local persistence, verify Swagger Bearer flow, and prepare DigitalOcean spec.") String content,
        @Schema(example = "550e8400-e29b-41d4-a716-446655440000") UUID ownerId,
        @Schema(example = "PRIVATE") NoteVisibility visibility,
        @Schema(example = "440e8400-e29b-41d4-a716-446655440000", nullable = true) UUID teamId,
        @Schema(example = "READ", nullable = true) SharePermission teamPermission,
        @Schema(example = "OWNER") NoteAccessLevel accessLevel,
        @Schema(example = "2026-12-20T12:00:00Z") Instant createdAt,
        @Schema(example = "2026-12-20T12:05:00Z") Instant updatedAt
) {
    public static NoteResponse from(Note note, NoteAccessLevel accessLevel) {
        return new NoteResponse(
                note.getId(),
                note.getTitle(),
                note.getContent(),
                note.getOwnerId(),
                note.getVisibility(),
                note.getTeamId(),
                note.getTeamPermission(),
                accessLevel,
                note.getCreatedAt(),
                note.getUpdatedAt());
    }
}
