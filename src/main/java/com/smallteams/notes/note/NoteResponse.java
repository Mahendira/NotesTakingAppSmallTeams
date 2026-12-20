package com.smallteams.notes.note;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Private note representation")
public record NoteResponse(
        @Schema(example = "770e8400-e29b-41d4-a716-446655440000") UUID id,
        @Schema(example = "Sprint 14 Planning Notes") String title,
        @Schema(example = "Finalize H2 local persistence, verify Swagger Bearer flow, and prepare DigitalOcean spec.") String content,
        @Schema(example = "550e8400-e29b-41d4-a716-446655440000") UUID ownerId,
        @Schema(example = "2026-12-20T12:00:00Z") Instant createdAt,
        @Schema(example = "2026-12-20T12:05:00Z") Instant updatedAt
) {
    public static NoteResponse from(Note note) {
        return new NoteResponse(
                note.getId(),
                note.getTitle(),
                note.getContent(),
                note.getOwnerId(),
                note.getCreatedAt(),
                note.getUpdatedAt());
    }
}
