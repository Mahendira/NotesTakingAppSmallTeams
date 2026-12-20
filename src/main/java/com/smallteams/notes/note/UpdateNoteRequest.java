package com.smallteams.notes.note;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Request payload to update an existing private note")
public record UpdateNoteRequest(
        @NotBlank(message = "Title is required")
        @Size(max = 200, message = "Title must be at most 200 characters")
        @Schema(example = "Sprint 14 Planning Notes (Updated)")
        String title,

        @NotBlank(message = "Content is required")
        @Size(max = 50000, message = "Content must be at most 50000 characters")
        @Schema(example = "Updated action items and release checklist.")
        String content
) {
}
