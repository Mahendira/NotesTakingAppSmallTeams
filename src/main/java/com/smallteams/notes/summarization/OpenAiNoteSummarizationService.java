package com.smallteams.notes.summarization;

import com.fasterxml.jackson.databind.JsonNode;
import com.smallteams.notes.common.exception.AiRateLimitException;
import com.smallteams.notes.common.exception.AiServiceUnavailableException;
import com.smallteams.notes.config.AiProperties;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

public class OpenAiNoteSummarizationService implements NoteSummarizationService {

    private static final Logger log = LoggerFactory.getLogger(OpenAiNoteSummarizationService.class);
    private static final String PLACEHOLDER_PREFIX = "YOUR_";

    private final RestClient restClient;
    private final AiProperties.OpenAiProperties config;

    public OpenAiNoteSummarizationService(RestClient restClient, AiProperties.OpenAiProperties config) {
        this.restClient = restClient;
        this.config = config;
    }

    @Override
    public SummaryResult summarize(String title, String content) {
        if (config == null || isUnconfiguredKey(config.apiKey())) {
            throw new AiServiceUnavailableException(
                    "OpenAI API key is not configured (placeholder active). Set OPENAI_API_KEY or switch AI_PROVIDER=stub.");
        }
        if (config.apiUrl() == null || config.apiUrl().isBlank()) {
            throw new AiServiceUnavailableException("OpenAI API URL is not configured.");
        }

        int maxInputChars = config.maxInputChars() > 0 ? config.maxInputChars() : 12000;
        String safeTitle = title != null ? title : "";
        String safeContent = content != null ? content : "";
        boolean truncated = safeContent.length() > maxInputChars;
        String boundedContent = truncated ? safeContent.substring(0, maxInputChars) : safeContent;

        Map<String, Object> requestBody = Map.of(
                "model", config.model(),
                "max_tokens", config.maxOutputTokens() > 0 ? config.maxOutputTokens() : 200,
                "temperature", 0.2,
                "messages", List.of(
                        Map.of(
                                "role", "system",
                                "content", "You summarize private team notes concisely in 2-4 sentences without inventing facts."),
                        Map.of(
                                "role", "user",
                                "content", "Title: " + safeTitle + "\n\nNote:\n" + boundedContent)));

        int maxAttempts = Math.max(1, config.maxRetries() + 1);
        RuntimeException lastFailure = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                JsonNode response = restClient
                        .post()
                        .uri(config.apiUrl())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + config.apiKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(requestBody)
                        .retrieve()
                        .body(JsonNode.class);

                String summary = extractSummary(response);
                return new SummaryResult(summary, "openai", config.model(), truncated);
            } catch (HttpClientErrorException.TooManyRequests ex) {
                log.warn("OpenAI rate limit encountered (HTTP 429) on attempt {}/{}", attempt, maxAttempts);
                throw new AiRateLimitException("AI summarization rate limit exceeded. Please retry later.");
            } catch (HttpClientErrorException ex) {
                log.warn("OpenAI client error (HTTP {}) during summarization", ex.getStatusCode().value());
                throw new AiServiceUnavailableException(
                        "AI summarization provider rejected the request (HTTP " + ex.getStatusCode().value() + ").");
            } catch (HttpServerErrorException | ResourceAccessException ex) {
                log.warn("Transient AI summarization error on attempt {}/{}: {}", attempt, maxAttempts, ex.getClass().getSimpleName());
                lastFailure = ex;
                if (attempt < maxAttempts) {
                    sleepQuietly(200L * attempt);
                }
            }
        }

        throw new AiServiceUnavailableException(
                "AI summarization service is temporarily unavailable after " + maxAttempts + " attempts.", lastFailure);
    }

    private boolean isUnconfiguredKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return true;
        }
        String trimmed = apiKey.trim();
        return trimmed.startsWith(PLACEHOLDER_PREFIX) || trimmed.contains("PLACEHOLDER");
    }

    private String extractSummary(JsonNode response) {
        if (response == null) {
            throw new AiServiceUnavailableException("AI summarization provider returned an empty response.");
        }
        JsonNode contentNode = response.path("choices").path(0).path("message").path("content");
        if (contentNode.isMissingNode() || contentNode.asText().isBlank()) {
            throw new AiServiceUnavailableException("AI summarization provider returned an unexpected payload.");
        }
        return contentNode.asText().trim();
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
