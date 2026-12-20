package com.smallteams.notes.bdd;

import com.smallteams.notes.common.exception.AiServiceUnavailableException;
import com.smallteams.notes.summarization.NoteSummarizationService;
import com.smallteams.notes.summarization.StubNoteSummarizationService;
import com.smallteams.notes.summarization.SummaryResult;
import io.cucumber.spring.CucumberContextConfiguration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

@CucumberContextConfiguration
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {com.smallteams.notes.NotesTakingApplication.class, CucumberSpringConfig.BddAiConfig.class})
@ActiveProfiles("test")
public class CucumberSpringConfig {

    @TestConfiguration
    static class BddAiConfig {

        @Bean
        @Primary
        SwitchableBddSummarizationService switchableBddSummarizationService() {
            return new SwitchableBddSummarizationService();
        }
    }

    public static class SwitchableBddSummarizationService implements NoteSummarizationService {
        private final StubNoteSummarizationService delegate = new StubNoteSummarizationService();
        private final AtomicBoolean failUnavailable = new AtomicBoolean(false);

        public void setFailUnavailable(boolean fail) {
            failUnavailable.set(fail);
        }

        @Override
        public SummaryResult summarize(String title, String content) {
            if (failUnavailable.get()) {
                throw new AiServiceUnavailableException("Simulated AI provider outage for BDD verification");
            }
            return delegate.summarize(title, content);
        }
    }
}
