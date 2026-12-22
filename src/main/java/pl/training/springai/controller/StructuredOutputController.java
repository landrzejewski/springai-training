package pl.training.springai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.converter.CompositeResponseTextCleaner;
import org.springframework.ai.converter.ListOutputConverter;
import org.springframework.ai.converter.MarkdownCodeBlockCleaner;
import org.springframework.ai.converter.ThinkingTagCleaner;
import org.springframework.ai.converter.WhitespaceCleaner;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.util.JacksonUtils;
import org.springframework.web.bind.annotation.*;
import pl.training.springai.model.PromptRequest;
import pl.training.springai.model.SentimentResult;
import pl.training.springai.model.SummaryResult;
import pl.training.springai.model.TranslationResult;

import java.util.List;
import java.util.Map;

/**
 * Ways of turning a model's answer into an object, from a plain prompt instruction to a custom converter.
 */
@RestController
@RequestMapping("structured")
public class StructuredOutputController {

    private final ChatClient openAiChatClient;
    private final ChatClient ollamaChatClient;

    public StructuredOutputController(OpenAiChatModel openAiChatModel, OllamaChatModel ollamaChatModel) {
        this.openAiChatClient = ChatClient.create(openAiChatModel);
        this.ollamaChatClient = ChatClient.create(ollamaChatModel);
    }

    @PostMapping("sentiment")
    public SentimentResult sentiment(@RequestBody PromptRequest promptRequest) {
        return prompt(openAiChatClient, "Rate the sentiment of the text from -1.0 (negative) to 1.0 (positive): {text}", promptRequest)
                .call()
                .entity(SentimentResult.class);
    }

    /**
     * The schema is sent as an API parameter and enforced by the provider, not only described in the prompt.
     * More reliable, but the model has to support it.
     */
    @PostMapping("sentiment-native")
    public SentimentResult sentimentNative(@RequestBody PromptRequest promptRequest) {
        return prompt(openAiChatClient, "Rate the sentiment of the text from -1.0 (negative) to 1.0 (positive): {text}", promptRequest)
                .call()
                .entity(SentimentResult.class, ChatClient.EntityParamSpec::useProviderStructuredOutput);
    }

    /**
     * For weaker models: clean the answer, validate it against the schema and repeat the call with the error if it does
     * not match.
     */
    @PostMapping("summary-validated")
    public SummaryResult summaryValidated(@RequestBody PromptRequest promptRequest,
                                          @RequestParam(defaultValue = "ollama") String provider) {
        // Order matters: remove the reasoning first, then the Markdown fence around the JSON
        var cleaner = CompositeResponseTextCleaner.builder()
                .addCleaner(new ThinkingTagCleaner())
                .addCleaner(new MarkdownCodeBlockCleaner())
                .addCleaner(new WhitespaceCleaner())
                .build();
        var converter = new BeanOutputConverter<>(SummaryResult.class, JacksonUtils.getDefaultJsonMapper(), cleaner);
        return prompt(chatClient(provider), "Summarize the following text in its original language: {text}", promptRequest)
                .call()
                .entity(converter, ChatClient.EntityParamSpec::validateSchema);
    }

    @PostMapping("keywords")
    public List<String> keywords(@RequestBody PromptRequest promptRequest) {
        return prompt(openAiChatClient, "Extract the key topics from the following text: {text}", promptRequest)
                .call()
                .entity(new ListOutputConverter());
    }

    @PostMapping("translation-custom")
    public TranslationResult translationCustom(@RequestBody PromptRequest promptRequest,
                                               @RequestParam(defaultValue = "ollama") String provider) {
        return prompt(chatClient(provider), "Translate the following text into English: {text}", promptRequest)
                .call()
                .entity(new KeyValueTranslationConverter());
    }

    /**
     * Shows what {@code entity()} adds to the prompt.
     */
    @GetMapping("schema")
    public Map<String, String> schema() {
        var converter = new BeanOutputConverter<>(SummaryResult.class);
        return Map.of("jsonSchema", converter.getJsonSchema(), "promptInstructions", converter.getFormat());
    }

    private static ChatClient.ChatClientRequestSpec prompt(ChatClient chatClient, String template, PromptRequest promptRequest) {
        return chatClient.prompt()
                .user(spec -> spec
                        .text(template)
                        .param("text", promptRequest.userPromptText()));
    }

    private ChatClient chatClient(String provider) {
        return "openai".equals(provider) ? openAiChatClient : ollamaChatClient;
    }

}
