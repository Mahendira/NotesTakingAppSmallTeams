package com.smallteams.notes.note;

import com.smallteams.notes.summarization.SummaryResult;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "AI-generated note summary response")
public record NoteSummaryResponse(
        @Schema(example = "770e8400-e29b-41d4-a716-446655440000") UUID noteId,
        @Schema(example = "The team plans to finalize H2 local persistence, verify Swagger Bearer auth, and prepare DigitalOcean deployment.") String summary,
        @Schema(example = "openai") String provider,
        @Schema(example = "gpt-4o-mini") String model,
        @Schema(example = "false") boolean truncated,
        @Schema(example = "2026-12-20T12:10:00Z") Instant generatedAt
) {
    public static NoteSummaryResponse from(UUID noteId, SummaryResult result) {
        return new NoteSummaryResponse(
                noteId,
                result.summary(),
                result.provider(),
                result.model(),
                result.truncated(),
                Instant.now());
    }
}
