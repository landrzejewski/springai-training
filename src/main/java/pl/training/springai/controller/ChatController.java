package pl.training.springai.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.chat.prompt.SystemPromptTemplate;
import org.springframework.ai.converter.MapOutputConverter;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.*;
import pl.training.springai.AppConfig;
import pl.training.springai.advisor.TimestampAdvisor;
import pl.training.springai.model.Book;
import pl.training.springai.model.PromptRequest;
import pl.training.springai.tools.DateTime;
import pl.training.springai.tools.DoubleValue;
import pl.training.springai.tools.Power;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Basics of {@code ChatClient}: prompts, templates, structured output, memory and tools.
 */
@RestController
public class ChatController {

    private static final Logger LOGGER = LoggerFactory.getLogger(ChatController.class);

    private final ChatClient chatClient;
    private final ChatClient sessionChatClient;
    private final SessionService sessionService;

    public ChatController(ChatClient chatClient,
                          @Qualifier(AppConfig.SESSION_CHAT_CLIENT) ChatClient sessionChatClient,
                          SessionService sessionService) {
        this.chatClient = chatClient;
        this.sessionChatClient = sessionChatClient;
        this.sessionService = sessionService;
    }

    @PostMapping("chat")
    public String chat(@RequestBody String text) {
        return chatClient.prompt(text)
                .call()
                .content();
    }

    /**
     * Returns the answer in fragments as the model generates it, instead of waiting for the whole text.
     */
    @PostMapping("chat-with-streaming")
    public Flux<String> chatWithStreaming(@RequestBody String text) {
        return chatClient.prompt(text)
                .stream()
                .content();
    }

    @PostMapping("chat-with-parametrized-prompt")
    public Flux<String> chatWithParametrizedPrompt(@RequestBody String topic) {
        return chatClient.prompt()
                .user(spec -> spec
                        .text("Tell me a joke about {topic}")
                        .param("topic", topic)
                )
                .stream()
                .content();
    }

    @Value("classpath:prompts/programmer-assistant.st")
    private Resource systemTemplateText;

    @PostMapping("chat-with-roles-and-external-template")
    public Flux<String> chatWithRolesAndExternalTemplate(
            @RequestBody String text,
            @RequestParam(defaultValue = "java") String programmingLanguage) {

        var userMessage = new UserMessage(text);

        Map<String, Object> params = Map.of("programming_language", programmingLanguage);
        var systemMessageTemplate = new SystemPromptTemplate(systemTemplateText);
        var systemMessage = systemMessageTemplate.createMessage(params);

        var prompt = new Prompt(systemMessage, userMessage);

        return chatClient.prompt(prompt)
                .stream()
                .content();
    }

    @PostMapping("chat-with-data-extracting-prompt")
    public String chatWithDataExtractingPrompt(@RequestBody String text) {
        return chatClient.prompt(text)
                .call()
                .content();
    }

    /**
     * {@code entity()} adds the JSON schema of the class to the prompt and maps the answer to an object.
     */
    @PostMapping("chat-with-structured-response")
    public Book chatWithStructuredResponse(@RequestBody String text) {
        return chatClient.prompt(text)
                .call()
                .entity(Book.class);
    }

    @PostMapping("chat-with-structured-list-response")
    public List<Book> chatWithStructuredListResponse(@RequestBody String text) {
        return chatClient.prompt(text)
                .call()
                // ParameterizedTypeReference keeps the generic type; validateSchema repeats the call if the JSON does
                // not match the schema
                .entity(new ParameterizedTypeReference<>() {}, ChatClient.EntityParamSpec::validateSchema);
    }

    /**
     * The same mechanism done by hand: the converter supplies the format instructions and then parses the answer.
     */
    @PostMapping("chat-with-structured-map-response")
    public Map<String, Object> chatWithStructuredMapResponse(@RequestBody String text) {
        var mapConverter = new MapOutputConverter();
        var format = mapConverter.getFormat();
        LOGGER.debug("Output format: {}", format);
        String template = """
        Input :  {input}
        {format}
        """;
        var promptTemplate = new PromptTemplate(template);
        var message = promptTemplate.createMessage(Map.of("input", text, "format", format));
        var promptMessage = new Prompt(List.of(message));
        var result = chatClient
                .prompt(promptMessage)
                .call()
                .content();
        return mapConverter.convert(result);
    }

    @Value("classpath:/prompts/few-shot.st")
    private Resource fewShot;

    @Value("classpath:/prompts/multi-step.st")
    private Resource multiStep;

    @Value("classpath:/prompts/travel.st")
    private Resource travel;

    @PostMapping("zero-shot")
    public Flux<String> zeroShot(@RequestBody String text) {
        return chatClient
                .prompt()
                .user(text)
                .stream()
                .content();
    }

    /**
     * A few examples show the model the expected labels and answer format.
     */
    @PostMapping("few-shot")
    public Flux<String> fewShot(@RequestBody String text) {
        var fewShotExamples = """
            Prompt: "Absolutely thrilled with my purchase! Everything works flawlessly."
            Answer: happy

            Prompt: "Fantastic service and excellent product quality, will buy again!"
            Answer: happy

            Prompt: "The product stopped working immediately; very frustrated with this buy."
            Answer: unhappy

            Prompt: "Item came shattered due to bad packaging, completely unusable."
            Answer: unhappy
            """;
        var systemPromptTemplate = new SystemPromptTemplate(fewShot);
        var systemMessage = systemPromptTemplate.createMessage(Map.of("few_shot_prompts", fewShotExamples));
        var prompt = new Prompt(List.of(systemMessage, new UserMessage(text)));
        return chatClient
                .prompt(prompt)
                .stream()
                .content();
    }

    @PostMapping("multi-step")
    public Flux<String> multiStep(@RequestBody String text) {
        var promptTemplate = new PromptTemplate(multiStep);
        var message = promptTemplate.createMessage(Map.of("input", text));
        var prompt = new Prompt(List.of(message));
        return chatClient
                .prompt(prompt)
                .stream()
                .content();
    }

    @PostMapping("travel-assistant")
    public Flux<String> roleAndContext(@RequestBody PromptRequest promptRequest) {
        var systemMessage = """
                You are an experienced travel advisor with in-depth knowledge of destinations worldwide,
                including cultural sites, accommodation and local transport.
                Tailor every recommendation to the traveller's context (group, dates, budget, preferences).
                Be concrete and concise. Do not invent exact prices or availability; give price ranges
                and remind the user to verify current offers. Answer in the language of the request.
                """;
        var promptTemplate = new PromptTemplate(travel);
        var message = promptTemplate.createMessage(Map.of("context", promptRequest.context(), "input", promptRequest.userPromptText()));
        var prompt = new Prompt(new SystemMessage(systemMessage), message);
        return chatClient
                .prompt(prompt)
                .stream()
                .content();
    }

    @PostMapping("chat-with-advisors")
    public Flux<String> chatWithAdvisors(@RequestBody String text) {
        return chatClient.prompt(text)
                .advisors(
                        SimpleLoggerAdvisor.builder().build(),
                        new TimestampAdvisor()
                )
                .stream()
                .content();
    }

    // Simplified on purpose: one history shared by all users and lost on restart.
    // The variant with an id below uses real sessions.
    private final List<Message> messages = Collections.synchronizedList(new ArrayList<>());

    /**
     * Manual memory: previous messages are summarized and passed as the system message, at the cost of an extra model
     * call.
     */
    @PostMapping("chat-with-conversation")
    public Flux<String> chatWithConversation(@RequestBody PromptRequest promptRequest) {
        var summary = getMessagesSummary();
        LOGGER.info("Conversation summary: {}", summary);
        messages.add(new UserMessage(promptRequest.userPromptText()));
        return chatClient
                .prompt()
                .system(summary)
                .user(promptRequest.userPromptText())
                .stream()
                .content();
    }

    private String getMessagesSummary() {
        String text;
        synchronized (messages) {
            text = messages.stream()
                    .map(Message::getText)
                    .collect(Collectors.joining("\n"));
        }
        if (text.isBlank()) {
            return "-";
        }
        return chatClient
                .prompt()
                .user(spec -> spec
                        .text("""
                                Summarize only the information explicitly stated in the source text, without adding
                                any external details or interpretations. Present the most important facts in no more than 10 concise
                                sentences. Source text: {text}""")
                        .param("text", text)
                )
                .call()
                .content();
    }

    /**
     * Memory handled by advisors: the id selects the conversation, and history is loaded and saved automatically.
     */
    @PostMapping("chat-with-conversation/{id}")
    public Flux<String> chatWithConversationId(
            @RequestBody PromptRequest promptRequest,
            @PathVariable String id) {
        return sessionChatClient.prompt()
                .user(promptRequest.userPromptText())
                .advisors(SessionAdvisors.session(id))
                .stream()
                .content();
    }

    @DeleteMapping("chat-with-conversation/{id}")
    public void deleteChatConversation(@PathVariable String id) {
        sessionService.delete(id);
    }

    /**
     * The model only asks for a tool call; Spring AI runs the method and sends the result back to the model.
     */
    @PostMapping("chat-with-tools")
    public Flux<String> chatWithTools(@RequestBody PromptRequest promptRequest) {
        var callbacks = FunctionToolCallback.builder("power", new Power())
                .description("Calculates the square of a number (value * value)")
                .inputType(DoubleValue.class)
                .build();

        return chatClient.prompt(promptRequest.userPromptText())
                .tools(new DateTime(), callbacks)
                // Data for the tools which is not sent to the model. A tool with a ToolContext parameter fails if the
                // context is empty.
                .toolContext(Map.of("userId", "123"))
                .stream()
                .content();
    }

}
