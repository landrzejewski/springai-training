package pl.training.springai.controller;

import org.springframework.ai.chat.cache.semantic.SemanticCacheAdvisor;
import org.springframework.ai.chat.client.AdvisorParams;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.api.MemoryAdvisor;
import org.springframework.ai.chat.client.advisor.vectorstore.VectorStoreChatMemoryAdvisor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.redis.cache.semantic.DefaultSemanticCache;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.*;
import pl.training.springai.advisor.CanaryWordAdvisor;
import pl.training.springai.advisor.ObservabilityAdvisor;
import pl.training.springai.advisor.PromptLeakJudgeAdvisor;
import pl.training.springai.advisor.SafetyAdvisor;
import pl.training.springai.advisor.SelfRefineAdvisor;
import pl.training.springai.advisor.TimestampAdvisor;
import pl.training.springai.exercises.advisor.PiiMaskingAdvisor;
import pl.training.springai.exercises.advisor.UsageAdvisor;
import pl.training.springai.model.PromptRequest;
import pl.training.springai.tools.DateTime;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Built-in and custom advisors. An advisor wraps the model call like a servlet filter: a lower order means it sees
 * the request earlier and the response later.
 */
@RestController
@RequestMapping("advisors")
public class AdvisorController {

    private static final int SELF_REFINE_SUCCESS_RATING = 4;
    private static final int SELF_REFINE_MAX_ATTEMPTS = 3;
    private static final int VECTOR_MEMORY_TOP_K = 5;
    private static final Duration SEMANTIC_CACHE_TTL = Duration.ofMinutes(30);

    private final ChatClient chatClient;
    private final ChatClient selfRefiningChatClient;
    private final ChatClient vectorMemoryChatClient;
    private final ObjectProvider<DefaultSemanticCache> semanticCache;
    private final List<AdvisorOrder> advisorOrders;

    public AdvisorController(OpenAiChatModel chatModel, OllamaChatModel ollamaChatModel, EmbeddingModel embeddingModel,
                             SessionService sessionService, ToolCallingManager toolCallingManager,
                             ObjectProvider<DefaultSemanticCache> semanticCache) {
        this.semanticCache = semanticCache;
        this.chatClient = ChatClient.create(chatModel);
        var selfRefineAdvisor = new SelfRefineAdvisor(chatModel, SELF_REFINE_SUCCESS_RATING, SELF_REFINE_MAX_ATTEMPTS);
        // The small local model writes and the larger one judges, which makes the improvement between attempts visible
        this.selfRefiningChatClient = ChatClient.builder(ollamaChatModel)
                .defaultAdvisors(selfRefineAdvisor)
                .build();
        // Instead of the latest messages, this memory recalls the past messages most similar to the current question
        this.vectorMemoryChatClient = ChatClient.builder(chatModel)
                .defaultAdvisors(VectorStoreChatMemoryAdvisor.builder(SimpleVectorStore.builder(embeddingModel).build())
                        .defaultTopK(VECTOR_MEMORY_TOP_K)
                        .build())
                .build();
        var advisors = Stream.<Advisor>of(
                selfRefineAdvisor,
                ToolCallingAdvisor.builder().toolCallingManager(toolCallingManager).build(),
                SafeGuardAdvisor.builder().sensitiveWords(List.of()).build(),
                SimpleLoggerAdvisor.builder().build(),
                CanaryWordAdvisor.builder().build(),
                SafetyAdvisor.builder().ollamaChatModel(ollamaChatModel).build(),
                PromptLeakJudgeAdvisor.builder().ollamaChatModel(ollamaChatModel).build(),
                new ObservabilityAdvisor(),
                new TimestampAdvisor(),
                new PiiMaskingAdvisor(),
                new UsageAdvisor());
        this.advisorOrders = Stream.concat(advisors, SessionAdvisors.builder(sessionService).build().stream())
                .sorted(Comparator.comparingInt(Advisor::getOrder))
                .map(advisor -> new AdvisorOrder(advisor.getName(), advisor.getOrder()))
                .toList();
    }

    /**
     * Shows the resulting order. It follows from {@code getOrder()}, not from the order of registration.
     */
    @GetMapping("order")
    public List<AdvisorOrder> order() {
        return advisorOrders;
    }

    @PostMapping("observability")
    public Flux<String> observability(@RequestBody PromptRequest promptRequest) {
        return chatClient.prompt(promptRequest.userPromptText())
                .advisors(new ObservabilityAdvisor())
                .stream()
                .content();
    }

    @PostMapping("self-refine")
    public Map<String, Object> selfRefine(@RequestBody PromptRequest promptRequest) {
        var response = selfRefiningChatClient.prompt(promptRequest.userPromptText())
                .call()
                .chatClientResponse();
        var chatResponse = response.chatResponse();
        return Map.of(
                "answer", String.valueOf(chatResponse.getResult().getOutput().getText()),
                "evaluations", response.context().get(SelfRefineAdvisor.EVALUATIONS_CONTEXT_KEY),
                "totalTokens", chatResponse.getMetadata().getUsage().getTotalTokens());
    }

    @PostMapping("vector-memory/{conversationId}")
    public String vectorMemory(@PathVariable String conversationId, @RequestBody PromptRequest promptRequest) {
        return vectorMemoryChatClient.prompt(promptRequest.userPromptText())
                .advisors(spec -> spec.param(MemoryAdvisor.CONVERSATION_ID, conversationId))
                .call()
                .content();
    }

    /**
     * Ask the same thing twice in different words: the second answer comes from Redis, which shows in
     * {@code durationMs}.
     */
    @PostMapping("semantic-cache")
    public Map<String, Object> semanticCache(@RequestBody PromptRequest promptRequest,
                                             @RequestParam(defaultValue = "training") String scope) {
        var advisor = SemanticCacheAdvisor.builder()
                .cache(semanticCache.getObject())
                // Entries are shared only within a scope. In a real application use the user or tenant,
                // so that nobody gets an answer meant for someone else.
                .scopeResolver(_ -> scope)
                .ttl(SEMANTIC_CACHE_TTL)
                .build();
        var start = System.nanoTime();
        var answer = chatClient.prompt(promptRequest.userPromptText())
                .advisors(advisor)
                .call()
                .content();
        return Map.of("answer", String.valueOf(answer), "durationMs", (System.nanoTime() - start) / 1_000_000);
    }

    @DeleteMapping("semantic-cache")
    public void clearSemanticCache() {
        semanticCache.getObject().clear();
    }

    /**
     * Without the tool-calling advisor nobody executes the tools: the response contains the calls requested by the
     * model and the application decides what to do with them.
     */
    @PostMapping("no-tool-loop")
    public Map<String, Object> noToolLoop(@RequestBody PromptRequest promptRequest) {
        var output = chatClient.prompt(promptRequest.userPromptText())
                .tools(new DateTime())
                .advisors(AdvisorParams.toolCallingAdvisorAutoRegister(false))
                .call()
                .chatResponse()
                .getResult()
                .getOutput();
        return Map.of("text", String.valueOf(output.getText()), "toolCalls", output.getToolCalls());
    }

    public record AdvisorOrder(String name, int order) {
    }

}
