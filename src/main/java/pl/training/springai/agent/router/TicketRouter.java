package pl.training.springai.agent.router;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Routing: the first call classifies the ticket, the second answers it with the instructions of a specialist.
 */
@Component
public class TicketRouter {

    private static final Logger LOGGER = LoggerFactory.getLogger(TicketRouter.class);

    private static final String CLASSIFY_PROMPT = """
            Classify the customer ticket into exactly one category:
            %s
            Give the reasoning in one sentence.""".formatted(Arrays.stream(TicketCategory.values())
            .map(category -> "- " + category + ": " + category.description())
            .collect(Collectors.joining("\n")));

    private final ChatClient chatClient;

    public TicketRouter(OpenAiChatModel chatModel) {
        this.chatClient = ChatClient.create(chatModel);
    }

    public RoutedTicket route(String ticket) {
        var classification = classify(ticket);
        LOGGER.info("[ROUTER] {} - {}", classification.category(), classification.reasoning());
        var reply = chatClient.prompt()
                .system(classification.category().instructions() + "\nAnswer in the language of the ticket.")
                .user(ticket)
                .call()
                .content();
        return new RoutedTicket(classification.category(), classification.reasoning(), reply);
    }

    private Classification classify(String ticket) {
        return chatClient.prompt()
                .system(CLASSIFY_PROMPT)
                .user(ticket)
                .call()
                .entity(Classification.class, ChatClient.EntityParamSpec::validateSchema);
    }

    // An enum limits the model to known categories, as its values become part of the JSON schema
    private record Classification(TicketCategory category, String reasoning) {
    }

}
