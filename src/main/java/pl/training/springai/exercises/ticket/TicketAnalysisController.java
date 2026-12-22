package pl.training.springai.exercises.ticket;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.SystemPromptTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Structured analysis of customer messages, for a single message and for a batch.
 */
@RestController
@RequestMapping("ticket-analysis")
public class TicketAnalysisController {

    private static final Logger LOGGER = LoggerFactory.getLogger(TicketAnalysisController.class);
    private static final int MAX_RETRIES = 2;

    private final ChatClient chatClient;

    @Value("classpath:/prompts/ticket-analysis.st")
    private Resource ticketAnalysisTemplate;

    public TicketAnalysisController(ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    @PostMapping(consumes = "text/plain")
    public TicketAnalysis analyze(@RequestBody String message, @RequestParam(defaultValue = "pl") String language) {
        return withRetry(() -> chatClient.prompt(createPrompt(message, language))
                .call()
                .entity(TicketAnalysis.class));
    }

    /**
     * One call for all messages: cheaper and faster, but the model may skip or mix up entries, hence the size check.
     */
    @PostMapping("batch")
    public List<TicketAnalysis> analyzeBatch(@RequestBody List<String> messages,
                                             @RequestParam(defaultValue = "pl") String language) {
        var numberedMessages = IntStream.range(0, messages.size())
                .mapToObj(index -> "Message %d:\n%s".formatted(index + 1, messages.get(index)))
                .collect(Collectors.joining("\n\n"));
        var userText = """
                Analyze each of the following %d customer messages independently.
                Return a JSON array with exactly %d elements, one analysis per message,
                in exactly the same order as the messages.

                %s
                """.formatted(messages.size(), messages.size(), numberedMessages);
        List<TicketAnalysis> result = withRetry(() -> chatClient.prompt(createPrompt(userText, language))
                .call()
                .entity(new ParameterizedTypeReference<List<TicketAnalysis>>() {}));
        if (result.size() != messages.size()) {
            throw new TicketAnalysisException("Model returned %d analyses for %d messages"
                    .formatted(result.size(), messages.size()), null);
        }
        return result;
    }

    /**
     * One call per message: slower, but the messages cannot influence each other.
     */
    @PostMapping("batch-separate")
    public List<TicketAnalysis> analyzeBatchSeparately(@RequestBody List<String> messages,
                                                       @RequestParam(defaultValue = "pl") String language) {
        return messages.stream()
                .map(message -> analyze(message, language))
                .toList();
    }

    private Prompt createPrompt(String userText, String language) {
        var systemMessage = new SystemPromptTemplate(ticketAnalysisTemplate)
                .createMessage(Map.of("language", language));
        return new Prompt(systemMessage, new UserMessage(userText));
    }

    private <T> T withRetry(Supplier<T> action) {
        RuntimeException lastException = null;
        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            try {
                var result = action.get();
                if (result != null) {
                    return result;
                }
                LOGGER.warn("Ticket analysis attempt {} returned no content", attempt + 1);
            // Retry only when the answer could not be converted; other errors, such as a wrong API key, would just
            // repeat
            } catch (IllegalStateException exception) {
                lastException = exception;
                LOGGER.warn("Ticket analysis attempt {} failed: {}", attempt + 1, exception.getMessage());
            }
        }
        throw new TicketAnalysisException("Model did not return a valid analysis after %d attempts"
                .formatted(MAX_RETRIES + 1), lastException);
    }

    @ExceptionHandler(TicketAnalysisException.class)
    public ProblemDetail onTicketAnalysisException(TicketAnalysisException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, exception.getMessage());
    }

}
