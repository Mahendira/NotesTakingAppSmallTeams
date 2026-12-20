package com.smallteams.notes.summarization;

public interface NoteSummarizationService {
    SummaryResult summarize(String title, String content);
}
