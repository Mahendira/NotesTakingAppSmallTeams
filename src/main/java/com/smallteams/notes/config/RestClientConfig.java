package com.smallteams.notes.config;

import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class RestClientConfig {

    @Bean
    public RestClient openAiRestClient(AiProperties aiProperties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        int connectMs = aiProperties.openai() != null ? aiProperties.openai().connectTimeoutMs() : 3000;
        int readMs = aiProperties.openai() != null ? aiProperties.openai().readTimeoutMs() : 15000;
        factory.setConnectTimeout(Duration.ofMillis(connectMs));
        factory.setReadTimeout(Duration.ofMillis(readMs));
        return RestClient.builder()
                .requestFactory(factory)
                .build();
    }
}
