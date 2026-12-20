package com.smallteams.notes.summarization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withTooManyRequests;

import com.smallteams.notes.common.exception.AiRateLimitException;
import com.smallteams.notes.common.exception.AiServiceUnavailableException;
import com.smallteams.notes.config.AiProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class OpenAiNoteSummarizationServiceUnitTest {

    private static final String API_URL = "https://api.openai.com/v1/chat/completions";

    @Test
    void rejectsPlaceholderApiKey() {
        RestClient client = RestClient.builder().build();
        AiProperties.OpenAiProperties props = new AiProperties.OpenAiProperties(
                API_URL, "YOUR_OPENAI_API_KEY_PLACEHOLDER", "gpt-4o-mini", 3000, 15000, 1, 1000, 200);
        OpenAiNoteSummarizationService service = new OpenAiNoteSummarizationService(client, props);

        assertThatThrownBy(() -> service.summarize("Title", "Body"))
                .isInstanceOf(AiServiceUnavailableException.class)
                .hasMessageContaining("not configured");
    }

    @Test
    void extractsSummaryAndMarksTruncationWhenContentExceedsLimit() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(API_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        """
                        {"choices":[{"message":{"content":"Short AI summary."}}]}
                        """,
                        MediaType.APPLICATION_JSON));

        AiProperties.OpenAiProperties props = new AiProperties.OpenAiProperties(
                API_URL, "sk-test-valid-key", "gpt-4o-mini", 3000, 15000, 1, 10, 200);
        OpenAiNoteSummarizationService service = new OpenAiNoteSummarizationService(builder.build(), props);

        SummaryResult result = service.summarize("My Note", "This content is definitely longer than ten chars.");

        assertThat(result.summary()).isEqualTo("Short AI summary.");
        assertThat(result.provider()).isEqualTo("openai");
        assertThat(result.truncated()).isTrue();
        server.verify();
    }

    @Test
    void mapsRateLimitToAiRateLimitException() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(API_URL))
                .andRespond(withTooManyRequests());

        AiProperties.OpenAiProperties props = new AiProperties.OpenAiProperties(
                API_URL, "sk-test-valid-key", "gpt-4o-mini", 3000, 15000, 1, 1000, 200);
        OpenAiNoteSummarizationService service = new OpenAiNoteSummarizationService(builder.build(), props);

        assertThatThrownBy(() -> service.summarize("Title", "Body"))
                .isInstanceOf(AiRateLimitException.class);
    }

    @Test
    void retriesOnTransientServerErrorAndFailsCleanly() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(API_URL)).andRespond(withServerError());
        server.expect(requestTo(API_URL)).andRespond(withServerError());

        AiProperties.OpenAiProperties props = new AiProperties.OpenAiProperties(
                API_URL, "sk-test-valid-key", "gpt-4o-mini", 3000, 15000, 1, 1000, 200);
        OpenAiNoteSummarizationService service = new OpenAiNoteSummarizationService(builder.build(), props);

        assertThatThrownBy(() -> service.summarize("Title", "Body"))
                .isInstanceOf(AiServiceUnavailableException.class)
                .hasMessageContaining("2 attempts");
        server.verify();
    }

    @Test
    void rejectsNullContentInOpenAiResponse() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(API_URL))
                .andRespond(withSuccess(
                        """
                        {"choices":[{"message":{"content":null}}]}
                        """,
                        MediaType.APPLICATION_JSON));

        AiProperties.OpenAiProperties props = new AiProperties.OpenAiProperties(
                API_URL, "sk-test-valid-key", "gpt-4o-mini", 3000, 15000, 0, 1000, 200);
        OpenAiNoteSummarizationService service = new OpenAiNoteSummarizationService(builder.build(), props);

        assertThatThrownBy(() -> service.summarize("Title", "Body"))
                .isInstanceOf(AiServiceUnavailableException.class)
                .hasMessageContaining("unexpected payload");
    }

    @Test
    void stubSummarizationIsDeterministic() {
        StubNoteSummarizationService stub = new StubNoteSummarizationService();
        SummaryResult result = stub.summarize("Standup", "Shipped API docs and fixed Flyway schema.");

        assertThat(result.provider()).isEqualTo("stub");
        assertThat(result.summary()).contains("Standup").contains("Shipped API docs");
        assertThat(result.truncated()).isFalse();
    }
}
