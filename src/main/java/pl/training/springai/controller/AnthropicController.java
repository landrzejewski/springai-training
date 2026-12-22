package pl.training.springai.controller;

import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.ThinkingConfigAdaptive;
import org.springframework.ai.anthropic.AnthropicCacheOptions;
import org.springframework.ai.anthropic.AnthropicCacheStrategy;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.anthropic.AnthropicCitationDocument;
import org.springframework.ai.anthropic.AnthropicSkill;
import org.springframework.ai.anthropic.AnthropicSkillsResponseHelper;
import org.springframework.ai.anthropic.AnthropicWebSearchTool;
import org.springframework.ai.anthropic.Citation;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.part.ReasoningPart;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import pl.training.springai.model.PromptRequest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Features specific to Anthropic models. The bean also exists without an API key, so the application starts normally
 * and these endpoints answer 503 until {@code ANTHROPIC_API_KEY} is set.
 */
@RestController
@RequestMapping("providers/anthropic")
public class AnthropicController {

    private static final Path SKILLS_DIRECTORY = Path.of("target", "skills");
    private static final int MAX_TOKENS = 16_000;
    private static final long MAX_WEB_SEARCHES = 3;

    private static final String LIBRARIAN_PROMPT = """
            You are the librarian of the training library. Recommend books only from the catalog below.

            Books catalog (JSON):
            """;

    private final AnthropicChatModel chatModel;
    private final boolean configured;
    private final String booksCatalog;

    public AnthropicController(AnthropicChatModel chatModel,
                               @Value("${spring.ai.anthropic.api-key:}") String apiKey,
                               @Value("classpath:books-catalog.json") Resource booksCatalog) throws IOException {
        this.chatModel = chatModel;
        this.configured = !apiKey.isBlank();
        this.booksCatalog = booksCatalog.getContentAsString(StandardCharsets.UTF_8);
    }

    /**
     * The long, unchanging system prompt is cached by the provider. The first call writes the cache and the next ones
     * read it, which is cheaper and faster. Compare both counters in the response.
     */
    @PostMapping("prompt-caching")
    public Map<String, Object> promptCaching(@RequestBody PromptRequest promptRequest) {
        var response = chatClient().prompt()
                .system(LIBRARIAN_PROMPT + booksCatalog)
                .user(promptRequest.userPromptText())
                .options(AnthropicChatOptions.builder()
                        .cacheOptions(AnthropicCacheOptions.builder()
                                .strategy(AnthropicCacheStrategy.SYSTEM_ONLY)
                                .build()))
                .call()
                .chatResponse();
        var usage = response.getMetadata().getUsage();
        return Map.of(
                "answer", answer(response),
                "promptTokens", usage.getPromptTokens(),
                "cacheWriteInputTokens", Objects.requireNonNullElse(usage.getCacheWriteInputTokens(), 0L),
                "cacheReadInputTokens", Objects.requireNonNullElse(usage.getCacheReadInputTokens(), 0L));
    }

    /**
     * Adaptive thinking: the model decides how much to reason, {@code effort} sets how thorough it should be.
     * Reasoning uses output tokens too, hence the higher {@code maxTokens}.
     */
    @PostMapping("thinking")
    public Map<String, Object> thinking(@RequestBody PromptRequest promptRequest) {
        var response = chatClient().prompt(promptRequest.userPromptText())
                .options(AnthropicChatOptions.builder()
                        .maxTokens(MAX_TOKENS)
                        .thinkingAdaptive(ThinkingConfigAdaptive.Display.SUMMARIZED)
                        .effort(OutputConfig.Effort.HIGH))
                .call()
                .chatResponse();
        var thinking = response.getResult().getOutput().getReasoning().stream()
                .map(ReasoningPart::text)
                .filter(Objects::nonNull)
                .toList();
        return Map.of("thinking", thinking, "answer", answer(response));
    }

    /**
     * The search runs on the provider's side, so no local tool is needed. {@code maxUses} limits the cost.
     */
    @PostMapping("web-search")
    public Map<String, Object> webSearch(@RequestBody PromptRequest promptRequest) {
        var response = chatClient().prompt(promptRequest.userPromptText())
                .options(AnthropicChatOptions.builder()
                        .maxTokens(MAX_TOKENS)
                        .webSearchTool(AnthropicWebSearchTool.builder()
                                .maxUses(MAX_WEB_SEARCHES)
                                .build()))
                .call()
                .chatResponse();
        return Map.of("answer", answer(response));
    }

    /**
     * The model marks which passages of the document support its answer.
     */
    @PostMapping("citations")
    public Map<String, Object> citations(@RequestBody PromptRequest promptRequest) {
        var catalogDocument = AnthropicCitationDocument.builder()
                .plainText(booksCatalog)
                .title("Training library catalog")
                .citationsEnabled(true)
                .build();
        var response = chatClient().prompt(promptRequest.userPromptText())
                .options(AnthropicChatOptions.builder()
                        .maxTokens(MAX_TOKENS)
                        .citationDocuments(catalogDocument))
                .call()
                .chatResponse();
        List<Citation> citations = response.getMetadata().getOrDefault("citations", List.of());
        return Map.of(
                "answer", answer(response),
                "citations", citations.stream()
                        .map(citation -> Map.of(
                                "document", String.valueOf(citation.getDocumentTitle()),
                                "citedText", citation.getCitedText()))
                        .toList());
    }

    /**
     * The skill creates a spreadsheet on the provider's side; the response only refers to the file, so it is downloaded
     * separately.
     */
    @PostMapping("skills")
    public Map<String, Object> skills(@RequestBody PromptRequest promptRequest) throws IOException {
        var response = chatClient().prompt(promptRequest.userPromptText())
                .options(AnthropicChatOptions.builder()
                        .maxTokens(MAX_TOKENS)
                        .skill(AnthropicSkill.XLSX))
                .call()
                .chatResponse();
        var files = AnthropicSkillsResponseHelper.downloadAllFiles(response, chatModel.getAnthropicClient(),
                Files.createDirectories(SKILLS_DIRECTORY));
        return Map.of("answer", answer(response), "files", files.stream().map(Path::toString).toList());
    }

    private ChatClient chatClient() {
        if (!configured) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Anthropic is not configured. Set ANTHROPIC_API_KEY and restart the application.");
        }
        return ChatClient.create(chatModel);
    }

    private static String answer(ChatResponse response) {
        return String.valueOf(response.getResult().getOutput().getText());
    }

}
