package pl.training.springai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.chat.prompt.SystemPromptTemplate;
import org.springframework.ai.converter.MapOutputConverter;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.*;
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

@RestController
public class ChatController {

    private final ChatClient chatClient;

    public ChatController(ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    @PostMapping("chat")
    public String chat(@RequestBody String text) {
        return chatClient.prompt(text)
                .call()
                .content();
    }

    @PostMapping("chat-with-streaming")
    public Flux<String> chatWithStreaming(@RequestBody String text) {
        return chatClient.prompt(text)
                .stream()
                .content()
                .map(String::toUpperCase);
    }

    @PostMapping("chat-with-parametrized-prompts")
    public Flux<String> chatWithParametrizedPrompts(@RequestBody String topic) {
        return chatClient.prompt()
                .user(spec -> spec
                        .text("Tell me a joke about {topic}")
                        .param("topic", topic)
                )
                .stream()
                .content()
                .map(String::toUpperCase);
    }

    @Value("classpath:prompts/programmer-assistant.st")
    private Resource systemTemplateText;

    @PostMapping("chat-with-roles-and-external-template")
    public Flux<String> chatWithRolesAndExternalTemplate(
            @RequestBody String text,
            @RequestParam(defaultValue = "java") String language) {
        var userMessage = new UserMessage(text);

        Map<String, Object> params = Map.of("programming_language", language);
        var systemPromptTemplate = new SystemPromptTemplate(systemTemplateText);
        var systemMessage = systemPromptTemplate.createMessage(params);

        var prompt = new Prompt(systemMessage, userMessage);

        return chatClient.prompt(prompt)
                .options(ChatOptions.builder()
                        .temperature(0.1)
                        .maxTokens(1024)
                        .model("gemma-4-31b")
                )
                .stream()
                .content();
    }

    @PostMapping("chat-with-data-extracting-prompt")
    public String chatWithDataExtractingPrompt(@RequestBody String text) {
        return chatClient.prompt(text)
                .call()
                .content();
    }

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
                .entity(new ParameterizedTypeReference<List<Book>>() {});
    }

    @PostMapping("chat-with-structured-map-response")
    public Map<String, Object> chatWithStructuredMapResponse(@RequestBody String text) {
        var mapConverter = new MapOutputConverter();
        var format = mapConverter.getFormat();
        System.out.println("format: " + format);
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

    private final List<Message> messages = Collections.synchronizedList(new ArrayList<>());;

    @PostMapping("chat-with-conversation")
    public Flux<String> chatWithConversation(@RequestBody PromptRequest promptRequest) {
        var summary = getMessagesSummary();
        System.out.println("******************************************");
        System.out.printf(summary);
        System.out.println("\u005cn******************************************");
        messages.add(new UserMessage(promptRequest.userPromptText()));
        return chatClient
                .prompt()
                .system(summary)
                .user(promptRequest.userPromptText())
                .stream()
                .content();
    }

    private String getMessagesSummary() {
        var text = messages.stream()
                .map(Message::getText)
                .collect(Collectors.joining());
        System.out.println("Text: " + text);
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

    @PostMapping("chat-with-conversation/{id}")
    public Flux<String> chatWithStreaming(@RequestBody String text, @PathVariable String id) {
        return chatClient.prompt(text)
                .advisors(SessionAdvisors.session(id))
                .stream()
                .content();
    }

    private static final String DEFAULT_SESSION_ID = "default";

    @PostMapping("chat-with-tools")
    public Flux<String> chatWithTools(@RequestBody String text) {
        var callbacks = FunctionToolCallback.builder("power", new Power())
                .description("Calculates the square of a number (value * value")
                .inputType(DoubleValue.class)
                .build();

        return chatClient.prompt(text)
                .tools(new DateTime(), callbacks)
                .toolContext(Map.of("userId", "123"))
                .advisors(SessionAdvisors.session(DEFAULT_SESSION_ID))
                .stream()
                .content();
    }

}
