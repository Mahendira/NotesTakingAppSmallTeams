package com.smallteams.notes.summarization;

public record SummaryResult(
        String summary,
        String provider,
        String model,
        boolean truncated
) {
}
