package pl.training.springai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfig {

    @Bean
    public ChatClient openAiChatClient(OpenAiChatModel openAiChatModel) {
        //return ChatClient.create(openAiChatModel);
        return ChatClient.builder(openAiChatModel)
                // .defaultAdvisors()
                .build();
    }

}
