package pl.training.springai.exercises.support;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.*;
import pl.training.springai.AppConfig;
import pl.training.springai.exercises.kb.DocType;
import pl.training.springai.model.PromptRequest;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("support")
public class SupportController {

    private final SupportAssistant supportAssistant;
    private final ChatClient chatClient;
    private final PgVectorStore vectorStore;

    public SupportController(SupportAssistant supportAssistant,
                             @Qualifier(AppConfig.SESSION_CHAT_CLIENT) ChatClient chatClient, PgVectorStore vectorStore) {
        this.supportAssistant = supportAssistant;
        this.chatClient = chatClient;
        this.vectorStore = vectorStore;
    }

    @PostMapping("{sessionId}")
    public Flux<String> chat(@PathVariable String sessionId,
                             @RequestBody PromptRequest promptRequest,
                             @RequestParam(defaultValue = "" + SupportOptions.DEFAULT_TOP_K) int topK,
                             @RequestParam(defaultValue = "" + SupportOptions.DEFAULT_THRESHOLD) double threshold,
                             @RequestParam(required = false) DocType docType,
                             @RequestParam(defaultValue = "false") boolean allowEmptyContext,
                             @RequestParam(defaultValue = "true") boolean compressQuery,
                             @RequestParam(required = false) Integer maxPerSource) {
        var options = new SupportOptions(topK, threshold, docType, allowEmptyContext, compressQuery, maxPerSource);
        return supportAssistant.stream(sessionId, promptRequest.userPromptText(), options);
    }

    @PostMapping("{sessionId}/structured")
    public SupportAnswer structured(@PathVariable String sessionId,
                                    @RequestBody PromptRequest promptRequest,
                                    @RequestParam(required = false) DocType docType) {
        var defaults = SupportOptions.defaults();
        var options = new SupportOptions(defaults.topK(), defaults.threshold(), docType, false, true, null);
        return supportAssistant.structured(sessionId, promptRequest.userPromptText(), options);
    }

    /**
     * The simpler {@code QuestionAnswerAdvisor} for comparison: it searches with the raw question, without query
     * transformation.
     */
    @PostMapping("{sessionId}/qa")
    public Flux<String> questionAnswer(@PathVariable String sessionId, @RequestBody PromptRequest promptRequest) {
        var advisor = QuestionAnswerAdvisor.builder(vectorStore)
                .searchRequest(SearchRequest.builder()
                        .topK(SupportOptions.DEFAULT_TOP_K)
                        .similarityThreshold(SupportOptions.DEFAULT_THRESHOLD)
                        .filterExpression(DocType.KNOWLEDGE_BASE_FILTER)
                        .build())
                .build();
        return chatClient.prompt()
                .user(promptRequest.userPromptText())
                .advisors(SessionAdvisors.session(SupportAssistant.SESSION_PREFIX + sessionId))
                .advisors(advisor)
                .stream()
                .content();
    }

}
