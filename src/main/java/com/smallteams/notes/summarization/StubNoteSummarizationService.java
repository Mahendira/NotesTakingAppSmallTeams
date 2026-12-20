package com.smallteams.notes.summarization;

public class StubNoteSummarizationService implements NoteSummarizationService {

    private static final int MAX_PREVIEW_CHARS = 180;

    @Override
    public SummaryResult summarize(String title, String content) {
        String normalized = content == null ? "" : content.trim().replaceAll("\\s+", " ");
        boolean truncated = normalized.length() > MAX_PREVIEW_CHARS;
        String excerpt = truncated ? normalized.substring(0, MAX_PREVIEW_CHARS).trim() + "..." : normalized;
        String safeTitle = (title == null || title.isBlank()) ? "Untitled" : title.trim();
        String summary = "Summary of '" + safeTitle + "': " + excerpt;
        return new SummaryResult(summary, "stub", "deterministic-stub-v1", truncated);
    }
}
