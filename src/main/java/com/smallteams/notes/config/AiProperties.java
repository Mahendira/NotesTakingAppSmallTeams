package com.smallteams.notes.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(
        String provider,
        OpenAiProperties openai
) {
    public record OpenAiProperties(
            String apiUrl,
            String apiKey,
            String model,
            int connectTimeoutMs,
            int readTimeoutMs,
            int maxRetries,
            int maxInputChars,
            int maxOutputTokens
    ) {
    }
}
