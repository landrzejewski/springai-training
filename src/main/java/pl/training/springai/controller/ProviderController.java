package pl.training.springai.controller;

import io.micrometer.context.ContextExecutorService;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.part.MessagePart;
import org.springframework.ai.chat.messages.part.ReasoningPart;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.responses.OpenAiResponsesChatModel;
import org.springframework.ai.openai.responses.OpenAiResponsesChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import pl.training.springai.model.PromptRequest;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

/**
 * The same {@code ChatClient} code running against different providers and APIs.
 */
@RestController
@RequestMapping("providers")
public class ProviderController {

    private final OpenAiChatModel openAiChatModel;
    private final OllamaChatModel ollamaChatModel;
    private final OpenAiResponsesChatModel responsesChatModel;

    public ProviderController(OpenAiChatModel openAiChatModel, OllamaChatModel ollamaChatModel,
                              ToolCallingManager toolCallingManager, ObservationRegistry observationRegistry,
                              @Value("${spring.ai.openai.base-url}") String baseUrl,
                              @Value("${spring.ai.openai.api-key}") String apiKey,
                              @Value("${spring.ai.openai.chat.model}") String model) {
        this.openAiChatModel = openAiChatModel;
        this.ollamaChatModel = ollamaChatModel;
        // Built by hand to use the Responses API next to the auto-configured Chat Completions model
        this.responsesChatModel = OpenAiResponsesChatModel.builder()
                .options(OpenAiResponsesChatOptions.builder()
                        .baseUrl(baseUrl)
                        .apiKey(apiKey)
                        .model(model)
                        .build())
                .toolCallingManager(toolCallingManager)
                .observationRegistry(observationRegistry)
                .build();
    }

    /**
     * Asks both models at the same time. The wrapped executor passes the observation context to the virtual threads,
     * so both calls belong to the trace of this request.
     */
    @PostMapping("compare")
    public List<ProviderAnswer> compare(@RequestBody PromptRequest promptRequest) {
        try (var executor = ContextExecutorService.wrap(Executors.newVirtualThreadPerTaskExecutor())) {
            var openAiAnswer = CompletableFuture.supplyAsync(() -> ask(openAiChatModel, promptRequest), executor);
            var ollamaAnswer = CompletableFuture.supplyAsync(() -> ask(ollamaChatModel, promptRequest), executor);
            return List.of(openAiAnswer.join(), ollamaAnswer.join());
        }
    }

    @PostMapping("responses-api")
    public ProviderAnswer responsesApi(@RequestBody PromptRequest promptRequest) {
        return ask(responsesChatModel, promptRequest);
    }

    /**
     * Reasoning is off by default (see {@code reasoning-effort} in application.yml) and enabled here per request.
     * Each provider has its own option for it, but the result is read in the same way.
     */
    @PostMapping("reasoning")
    public Map<String, Object> reasoning(@RequestBody PromptRequest promptRequest,
                                         @RequestParam(defaultValue = "openai") String provider) {
        return "ollama".equals(provider)
                ? reason(ollamaChatModel, OllamaChatOptions.builder().enableThinking(), promptRequest)
                : reason(openAiChatModel, OpenAiChatOptions.builder().reasoningEffort("medium"), promptRequest);
    }

    private static Map<String, Object> reason(ChatModel chatModel, ChatOptions.Builder<?> options, PromptRequest promptRequest) {
        var output = ChatClient.create(chatModel)
                .prompt(promptRequest.userPromptText())
                .options(options)
                .call()
                .chatResponse()
                .getResult()
                .getOutput();
        return Map.of(
                "reasoning", output.getReasoning().stream().map(ReasoningPart::text).toList(),
                "parts", output.getParts().stream().map(MessagePart::getClass).map(Class::getSimpleName).toList(),
                "answer", String.valueOf(output.getText()));
    }

    private static ProviderAnswer ask(ChatModel chatModel, PromptRequest promptRequest) {
        var start = System.nanoTime();
        var response = ChatClient.create(chatModel)
                .prompt(promptRequest.userPromptText())
                .call()
                .chatResponse();
        return new ProviderAnswer(
                response.getMetadata().getModel(),
                response.getResult().getOutput().getText(),
                response.getMetadata().getUsage().getTotalTokens(),
                (System.nanoTime() - start) / 1_000_000);
    }

    public record ProviderAnswer(String model, String answer, Integer totalTokens, long durationMs) {
    }

}
