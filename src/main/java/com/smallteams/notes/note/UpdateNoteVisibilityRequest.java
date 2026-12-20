package com.smallteams.notes.note;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Request payload to update a note's visibility between PRIVATE and TEAM")
public record UpdateNoteVisibilityRequest(
        @NotNull(message = "Visibility is required")
        @Schema(example = "TEAM")
        NoteVisibility visibility,

        @Schema(description = "Permission for teammates when visibility is TEAM (defaults to READ)", example = "READ", nullable = true)
        SharePermission teamPermission
) {
}
