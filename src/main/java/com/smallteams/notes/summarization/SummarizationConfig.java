package com.smallteams.notes.summarization;

import com.smallteams.notes.config.AiProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class SummarizationConfig {

    @Bean
    public NoteSummarizationService noteSummarizationService(
            AiProperties aiProperties, RestClient openAiRestClient) {
        if ("stub".equalsIgnoreCase(aiProperties.provider())) {
            return new StubNoteSummarizationService();
        }
        return new OpenAiNoteSummarizationService(openAiRestClient, aiProperties.openai());
    }
}
