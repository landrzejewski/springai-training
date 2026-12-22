package pl.training.springai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.MemoryAdvisor;
import org.springframework.ai.chat.client.advisor.toolsearch.ToolSearchToolCallingAdvisor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.ai.tool.toolsearch.ToolIndex;
import org.springframework.ai.tool.toolsearch.ToolReference;
import org.springframework.ai.tool.toolsearch.ToolSearchRequest;
import org.springframework.ai.tool.toolsearch.ToolSearchResponse;
import org.springframework.ai.tool.toolsearch.index.lucene.LuceneToolIndex;
import org.springframework.ai.tool.toolsearch.index.regex.RegexToolIndex;
import org.springframework.ai.tool.toolsearch.index.vectorstore.VectorToolIndex;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.*;
import pl.training.springai.model.PromptRequest;
import pl.training.springai.tools.BankTools;
import pl.training.springai.tools.DateTime;
import pl.training.springai.tools.DoubleValue;
import pl.training.springai.tools.Power;
import pl.training.springai.tools.RecordingToolIndex;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Tool search: instead of sending all tool definitions with every request, the model gets one search tool and loads
 * only the definitions it needs. Saves tokens and helps the model choose when there are many tools.
 */
@RestController
@RequestMapping("tools/search")
public class ToolSearchController {

    private static final int MAX_RESULTS = 3;

    // The default suffix is too gentle for the qwen model, which often answered without searching for a tool
    private static final String SYSTEM_SUFFIX = """


            You have access to a large catalog of tools: clocks, bank accounts, calculations and more. They are not \
            loaded up front. Before answering, always call `toolSearchTool` with a short English description of \
            the capability you need, e.g. "current time in a timezone", and then call the tool it returns. \
            Answer without searching only when the request is small talk.""";

    private final ChatClient chatClient;
    private final EmbeddingModel embeddingModel;
    private final ToolCallingManager toolCallingManager;
    private final ObjectProvider<ToolCallbackProvider> toolCallbackProvider;

    public ToolSearchController(OpenAiChatModel chatModel, EmbeddingModel embeddingModel, ToolCallingManager toolCallingManager,
                                ObjectProvider<ToolCallbackProvider> toolCallbackProvider) {
        this.chatClient = ChatClient.create(chatModel);
        this.embeddingModel = embeddingModel;
        this.toolCallingManager = toolCallingManager;
        this.toolCallbackProvider = toolCallbackProvider;
    }

    @PostMapping
    public Map<String, Object> chat(@RequestBody PromptRequest promptRequest,
                                    @RequestParam(defaultValue = "REGEX") IndexType index) {
        var toolIndex = new RecordingToolIndex(createIndex(index));
        var advisor = ToolSearchToolCallingAdvisor.builder()
                .toolCallingManager(toolCallingManager)
                .toolIndex(toolIndex)
                .systemMessageSuffix(SYSTEM_SUFFIX)
                .maxResults(MAX_RESULTS)
                .build();
        var answer = chatClient.prompt(promptRequest.userPromptText())
                .tools(toolCatalog())
                .toolContext(Map.of("userId", "tool-search"))
                .advisors(advisor)
                // The index is kept per conversation, a new id gives every request its own
                .advisors(spec -> spec.param(MemoryAdvisor.CONVERSATION_ID, UUID.randomUUID().toString()))
                .call()
                .content();
        return Map.of("answer", String.valueOf(answer), "toolSearches", toolIndex.searches());
    }

    /**
     * Search results without the model, for comparing the index types.
     */
    @PostMapping("preview")
    public ToolSearchResponse preview(@RequestBody PromptRequest promptRequest,
                                      @RequestParam(defaultValue = "REGEX") IndexType index) {
        var toolIndex = createIndex(index);
        var sessionId = UUID.randomUUID().toString();
        toolIndex.indexTools(sessionId, toolCatalog().stream()
                .map(ToolCallback::getToolDefinition)
                .map(definition -> ToolReference.builder()
                        .toolName(definition.name())
                        .summary(definition.description())
                        .build())
                .toList());
        return toolIndex.search(new ToolSearchRequest(sessionId, promptRequest.userPromptText(), MAX_RESULTS, null));
    }

    private Collection<ToolCallback> toolCatalog() {
        var power = FunctionToolCallback.builder("power", new Power())
                .description("Calculates the square of a number (value * value)")
                .inputType(DoubleValue.class)
                .build();
        var localTools = Stream.concat(Arrays.stream(ToolCallbacks.from(new DateTime(), new BankTools())), Stream.of(power));
        var remoteTools = toolCallbackProvider.stream()
                .flatMap(provider -> Arrays.stream(provider.getToolCallbacks()));
        var catalog = new LinkedHashMap<String, ToolCallback>();
        Stream.concat(localTools, remoteTools)
                // Tool names must be unique; on a conflict the local tool wins
                .forEach(tool -> catalog.putIfAbsent(tool.getToolDefinition().name(), tool));
        return List.copyOf(catalog.values());
    }

    private ToolIndex createIndex(IndexType type) {
        return switch (type) {
            // REGEX matches patterns, LUCENE matches words, VECTOR matches the meaning (needs an embedding call)
            case REGEX -> new RegexToolIndex();
            case LUCENE -> new LuceneToolIndex();
            case VECTOR -> new VectorToolIndex(SimpleVectorStore.builder(embeddingModel).build());
        };
    }

    public enum IndexType {
        REGEX, LUCENE, VECTOR
    }

}
