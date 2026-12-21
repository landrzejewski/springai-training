package pl.training.springai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.jdbc.JdbcSessionRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pl.training.springai.exercises.advisor.PiiMaskingAdvisor;
import pl.training.springai.exercises.advisor.UsageAdvisor;

@Configuration
public class AppConfig {

    @Bean
    public ChatClient openAiChatClient(OpenAiChatModel openAiChatModel, SessionService sessionService) {
        //return ChatClient.create(openAiChatModel);
        return ChatClient.builder(openAiChatModel)
                .defaultAdvisors(
                        SessionAdvisors.builder(sessionService)
                                .memory(config -> config.eventFilter(EventFilter.lastN(10)))
                                .build()
                                .getFirst(),
                        new PiiMaskingAdvisor(),
                        new UsageAdvisor()
                )
                .build();
    }

    @Bean
    public SessionRepository sessionRepository() {
        return InMemorySessionRepository.builder().build();
    }

}
