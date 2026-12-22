package pl.training.springai.exercises.support;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.postretrieval.document.DocumentPostProcessor;
import org.springframework.ai.rag.preretrieval.query.transformation.CompressionQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.vectorstore.filter.FilterExpressionTextParser;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import pl.training.springai.AppConfig;
import pl.training.springai.exercises.kb.DocType;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import static pl.training.springai.exercises.kb.KnowledgeBaseMetadata.SOURCE;

/**
 * Shop assistant combining conversation memory with RAG on the knowledge base.
 */
@Service
public class SupportAssistant {

    static final String SESSION_PREFIX = "support:";

    private final ChatClient chatClient;
    private final OpenAiChatModel chatModel;
    private final PgVectorStore vectorStore;
    private final PromptTemplate promptTemplate;
    private final PromptTemplate emptyContextPromptTemplate;

    public SupportAssistant(@Qualifier(AppConfig.SESSION_CHAT_CLIENT) ChatClient chatClient, OpenAiChatModel chatModel, PgVectorStore vectorStore,
                            @Value("classpath:/prompts/support-rag.st") Resource promptTemplate,
                            @Value("classpath:/prompts/support-empty-context.st") Resource emptyContextPromptTemplate) {
        this.chatClient = chatClient;
        this.chatModel = chatModel;
        this.vectorStore = vectorStore;
        this.promptTemplate = new PromptTemplate(promptTemplate);
        this.emptyContextPromptTemplate = new PromptTemplate(emptyContextPromptTemplate);
    }

    public Flux<String> stream(String sessionId, String question, SupportOptions options) {
        return prompt(sessionId, question, options)
                .stream()
                .content();
    }

    /**
     * Also returns the retrieved documents, which the evaluation needs to check whether the answer is based on them.
     */
    @SuppressWarnings("unchecked")
    public SupportReply call(String sessionId, String question, SupportOptions options) {
        var response = prompt(sessionId, question, options)
                .call()
                .chatClientResponse();
        var documents = (List<Document>) response.context()
                .getOrDefault(RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT, List.of());
        var answer = response.chatResponse() == null ? "" : response.chatResponse().getResult().getOutput().getText();
        return new SupportReply(answer, documents);
    }

    public SupportAnswer structured(String sessionId, String question, SupportOptions options) {
        return prompt(sessionId, question, options)
                .system("""
                        Odpowiedź zwróć jako JSON. Pole answer to sama odpowiedź (bez linii "Źródła:"),
                        pole sources to lista nazw plików, z których korzystasz.
                        Ustaw escalateToHuman na true, gdy: dokumentacja nie zawiera odpowiedzi, klient składa
                        reklamację lub skargę, prosi o wyjątek od zasad sklepu, pyta o swoje konkretne zamówienie
                        albo chce rozmawiać z konsultantem. W pozostałych przypadkach ustaw false.""")
                .call()
                .entity(SupportAnswer.class);
    }

    private ChatClient.ChatClientRequestSpec prompt(String sessionId, String question, SupportOptions options) {
        return chatClient.prompt()
                .user(question)
                .advisors(SessionAdvisors.session(SESSION_PREFIX + sessionId))
                .advisors(ragAdvisor(options))
                .advisors(docTypeFilter(options.docType()));
    }

    private Consumer<ChatClient.AdvisorSpec> docTypeFilter(DocType docType) {
        return advisorSpec -> {
            if (docType != null) {
                // Filter for this request only; joining strings is safe here, because the value comes from an enum
                advisorSpec.param(VectorStoreDocumentRetriever.FILTER_EXPRESSION, "docType == '%s'".formatted(docType.name()));
            }
        };
    }

    public RetrievalAugmentationAdvisor ragAdvisor(SupportOptions options) {
        return RetrievalAugmentationAdvisor.builder()
                .documentRetriever(VectorStoreDocumentRetriever.builder()
                        .vectorStore(vectorStore)
                        .topK(options.topK())
                        .similarityThreshold(options.threshold())
                        .filterExpression(new FilterExpressionTextParser().parse(DocType.KNOWLEDGE_BASE_FILTER))
                        .build())
                .queryTransformers(queryTransformers(options))
                .documentPostProcessors(postProcessors(options))
                .queryAugmenter(ContextualQueryAugmenter.builder()
                        .promptTemplate(promptTemplate)
                        .emptyContextPromptTemplate(emptyContextPromptTemplate)
                        .allowEmptyContext(options.allowEmptyContext())
                        .documentFormatter(SOURCE_AWARE_FORMATTER)
                        .build())
                .build();
    }

    /**
     * Turns a follow-up question into a standalone one based on the history. Without it "and who pays for that?" finds
     * nothing.
     */
    private List<QueryTransformer> queryTransformers(SupportOptions options) {
        var transformers = new ArrayList<QueryTransformer>();
        if (options.compressQuery()) {
            transformers.add(CompressionQueryTransformer.builder()
                    .chatClientBuilder(ChatClient.builder(chatModel))
                    .build());
        }
        return transformers;
    }

    private List<DocumentPostProcessor> postProcessors(SupportOptions options) {
        return options.maxPerSource() == null
                ? List.of()
                : List.of(new MaxPerSourceDocumentPostProcessor(options.maxPerSource()));
    }

    // The default formatter passes only the text; the model needs the file name to cite its sources
    static final Function<List<Document>, String> SOURCE_AWARE_FORMATTER = documents -> documents.stream()
            .map(document -> "[Źródło: %s]%n%s".formatted(document.getMetadata().get(SOURCE), document.getText()))
            .collect(Collectors.joining(System.lineSeparator() + System.lineSeparator()));

}
