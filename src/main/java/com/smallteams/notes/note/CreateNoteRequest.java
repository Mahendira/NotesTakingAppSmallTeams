package com.smallteams.notes.note;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Request payload to create a new note (defaults to PRIVATE visibility)")
public record CreateNoteRequest(
        @NotBlank(message = "Title is required")
        @Size(max = 200, message = "Title must be at most 200 characters")
        @Schema(example = "Sprint 14 Planning Notes")
        String title,

        @NotBlank(message = "Content is required")
        @Size(max = 50000, message = "Content must be at most 50000 characters")
        @Schema(example = "Finalize H2 local persistence, verify Swagger Bearer flow, and prepare DigitalOcean spec.")
        String content,

        @Schema(description = "Visibility level (defaults to PRIVATE)", example = "PRIVATE", nullable = true)
        NoteVisibility visibility,

        @Schema(description = "Team permission when visibility is TEAM (defaults to READ)", example = "READ", nullable = true)
        SharePermission teamPermission
) {
    public CreateNoteRequest(String title, String content) {
        this(title, content, null, null);
    }
}
