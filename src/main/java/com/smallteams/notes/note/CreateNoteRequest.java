package com.smallteams.notes.note;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Request payload to create a new private note")
public record CreateNoteRequest(
        @NotBlank(message = "Title is required")
        @Size(max = 200, message = "Title must be at most 200 characters")
        @Schema(example = "Sprint 14 Planning Notes")
        String title,

        @NotBlank(message = "Content is required")
        @Size(max = 50000, message = "Content must be at most 50000 characters")
        @Schema(example = "Finalize H2 local persistence, verify Swagger Bearer flow, and prepare DigitalOcean spec.")
        String content
) {
}
