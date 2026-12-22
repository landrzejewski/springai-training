package pl.training.springai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.postretrieval.document.DecisionDocumentReranker;
import org.springframework.ai.rag.preretrieval.query.expansion.MultiQueryExpander;
import org.springframework.ai.rag.preretrieval.query.transformation.CompressionQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.TranslationQueryTransformer;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.web.bind.annotation.*;
import pl.training.springai.model.PromptRequest;
import pl.training.springai.rag.CompanyDocumentStore;
import pl.training.springai.rag.Department;
import pl.training.springai.rag.PromptInjectionFilter;
import reactor.core.publisher.Flux;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Retrieval-augmented generation on company documents, from the basic version to a full pipeline.
 * {@code RetrievalAugmentationAdvisor} runs these steps: transform the query, expand it, retrieve documents,
 * post-process them and add them to the prompt. Load the documents first with the {@code ingest-*} endpoints.
 */
@RestController
public class RagController {

    private static final int DEFAULT_TOP_K = 5;
    private static final double DEFAULT_SIMILARITY_THRESHOLD = 0.2;
    // Stricter than the default, so that off-topic questions find nothing and trigger EMPTY_CONTEXT_PROMPT
    private static final double PIPELINE_SIMILARITY_THRESHOLD = 0.5;
    // Retrieve more documents than needed and let the reranker choose the best ones
    private static final int DECISION_CANDIDATES = 8;
    private static final int DECISION_TOP_K = 3;
    private static final int PREVIEW_LENGTH = 180;

    private static final String SYSTEM_PROMPT = """
            You are the assistant of Nordvik employees. Answer questions about company rules in the language of the question.
            Use only the provided context and quote exact limits, amounts and deadlines from it.""";

    private static final PromptTemplate CITING_PROMPT = new PromptTemplate("""
            Company documents:
            ---------------------
            {context}
            ---------------------
            Answer the question using only the documents above. After every statement give its source in square brackets,
            exactly as in the document header, e.g. [file.pdf, page 2]. If the documents do not contain the answer, say so.

            Question: {query}
            """);

    // This template is rendered without variables: a {query} placeholder here ends with an exception
    private static final PromptTemplate EMPTY_CONTEXT_PROMPT = new PromptTemplate("""
            The company documents do not answer the user's question. Reply in Polish that you can only help with company rules
            and suggest contacting the HR department. Do not answer the question itself.
            """);

    private final OpenAiChatModel chatModel;
    private final PgVectorStore pgVectorStore;
    private final CompanyDocumentStore documentStore;
    private final SessionService sessionService;
    private final DecisionModel decisionModel;

    public RagController(OpenAiChatModel chatModel, PgVectorStore pgVectorStore, CompanyDocumentStore documentStore,
                         SessionService sessionService, DecisionModel decisionModel) {
        this.chatModel = chatModel;
        this.pgVectorStore = pgVectorStore;
        this.documentStore = documentStore;
        this.sessionService = sessionService;
        this.decisionModel = decisionModel;
    }

    /**
     * Smallest working version. There is no metadata filter, so it searches everything in the store, including books.
     */
    @PostMapping("basic-rag-query")
    public Flux<String> basicRagQuery(@RequestBody PromptRequest promptRequest,
                                      @RequestParam(defaultValue = "pgvector") String storeType) {
        var retriever = VectorStoreDocumentRetriever.builder()
                .vectorStore(documentStore.vectorStore(storeType))
                .topK(DEFAULT_TOP_K)
                .similarityThreshold(DEFAULT_SIMILARITY_THRESHOLD)
                .build();
        return stream(promptRequest, RetrievalAugmentationAdvisor.builder()
                .documentRetriever(retriever)
                .build());
    }

    /**
     * Rewrites a chatty question into a search query and translates it into the language of the documents.
     */
    @PostMapping("rag-rewrite-query")
    public Flux<String> ragRewriteQuery(@RequestBody PromptRequest promptRequest,
                                        @RequestParam(defaultValue = "pgvector") String storeType) {
        var rewriteTransformer = RewriteQueryTransformer.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .targetSearchSystem("vector store with internal company policies")
                .build();
        var translationTransformer = TranslationQueryTransformer.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .targetLanguage("Polish")
                .build();
        return stream(promptRequest, RetrievalAugmentationAdvisor.builder()
                .queryTransformers(rewriteTransformer, translationTransformer)
                .documentRetriever(companyDocuments(documentStore.vectorStore(storeType), DEFAULT_TOP_K, DEFAULT_SIMILARITY_THRESHOLD))
                .build());
    }

    /**
     * Searches with several variants of the question and joins the results. Finds more, but costs an extra model call.
     */
    @PostMapping("rag-query-expander")
    public Flux<String> ragQueryExpander(@RequestBody PromptRequest promptRequest,
                                         @RequestParam(defaultValue = "pgvector") String storeType) {
        return stream(promptRequest, RetrievalAugmentationAdvisor.builder()
                .queryExpander(queryExpander())
                .documentRetriever(companyDocuments(documentStore.vectorStore(storeType), DEFAULT_TOP_K, DEFAULT_SIMILARITY_THRESHOLD))
                .build());
    }

    /**
     * All steps together, with sources in the answer and a controlled reply when nothing was found.
     */
    @PostMapping("rag-full-pipeline")
    public Flux<String> ragFullPipeline(@RequestBody PromptRequest promptRequest,
                                        @RequestParam(defaultValue = "4") int keepTopDocuments,
                                        @RequestParam(defaultValue = "false") boolean allowEmptyContext) {
        // No targetSearchSystem here: with a hint about company policies the rewriter makes even off-topic questions
        // look relevant
        var queryTransformer = RewriteQueryTransformer.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .build();
        var queryAugmenter = ContextualQueryAugmenter.builder()
                .promptTemplate(CITING_PROMPT)
                .emptyContextPromptTemplate(EMPTY_CONTEXT_PROMPT)
                .documentFormatter(RagController::formatWithSources)
                .allowEmptyContext(allowEmptyContext)
                .build();
        return stream(promptRequest, RetrievalAugmentationAdvisor.builder()
                .queryTransformers(queryTransformer)
                .queryExpander(queryExpander())
                .documentRetriever(companyDocuments(pgVectorStore, DEFAULT_TOP_K, PIPELINE_SIMILARITY_THRESHOLD))
                // Expanded queries return more documents than needed, keep only the best ones
                .documentPostProcessors((_, documents) -> documents.stream()
                        .sorted(Comparator.comparingDouble(RagController::score).reversed())
                        .limit(keepTopDocuments)
                        .toList())
                .queryAugmenter(queryAugmenter)
                .build());
    }

    /**
     * RAG without the advisor: search, build the context and call the model by hand.
     * The metadata filter narrows the search, e.g. to the documents of one department.
     */
    @PostMapping("rag-filter-by-metadata")
    public Flux<String> ragFilterByMetadata(@RequestBody PromptRequest promptRequest,
                                            @RequestParam(required = false) Department department,
                                            @RequestParam(required = false) String source) {
        var searchRequest = SearchRequest.builder()
                .query(promptRequest.userPromptText())
                .topK(DEFAULT_TOP_K)
                .similarityThreshold(DEFAULT_SIMILARITY_THRESHOLD)
                .filterExpression(CompanyDocumentStore.filter(department, source))
                .build();
        var context = formatWithSources(pgVectorStore.similaritySearch(searchRequest));
        return ChatClient.create(chatModel)
                .prompt()
                .system(SYSTEM_PROMPT + """

                        If the context is empty or does not contain the answer, say that you do not know.

                        CONTEXT:
                        """ + context)
                .user(promptRequest.userPromptText())
                .stream()
                .content();
    }

    /**
     * A follow-up such as "and abroad?" means nothing to a search engine. The history and the question are therefore
     * compressed into one standalone query, returned as {@code searchedQueries}.
     */
    @PostMapping("rag-conversational/{sessionId}")
    public Map<String, Object> ragConversational(@PathVariable String sessionId, @RequestBody PromptRequest promptRequest) {
        var searchedQueries = new CopyOnWriteArrayList<String>();
        var compressionTransformer = CompressionQueryTransformer.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .build();
        var retrievalAdvisor = RetrievalAugmentationAdvisor.builder()
                .queryTransformers(query -> {
                    var standaloneQuery = compressionTransformer.transform(query);
                    searchedQueries.add(standaloneQuery.text());
                    return standaloneQuery;
                })
                .documentRetriever(companyDocuments(pgVectorStore, DEFAULT_TOP_K, DEFAULT_SIMILARITY_THRESHOLD))
                .build();
        var answer = ChatClient.builder(chatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .defaultAdvisors(SessionAdvisors.builder(sessionService).build())
                .defaultAdvisors(retrievalAdvisor)
                .build()
                .prompt()
                .user(promptRequest.userPromptText())
                .advisors(SessionAdvisors.session("rag:" + sessionId))
                .call()
                .content();
        return Map.of("searchedQueries", searchedQueries, "answer", String.valueOf(answer));
    }

    /**
     * Decision models as post-processors: the first removes fragments with a prompt injection, the second reranks the
     * rest. The filter goes first, so the reranker works only on safe documents.
     */
    @PostMapping("rag-decision")
    public Map<String, Object> ragDecision(@RequestBody PromptRequest promptRequest) {
        var retrievalAdvisor = RetrievalAugmentationAdvisor.builder()
                .documentRetriever(companyDocuments(pgVectorStore, DECISION_CANDIDATES, DEFAULT_SIMILARITY_THRESHOLD))
                .documentPostProcessors(
                        new PromptInjectionFilter(decisionModel),
                        DecisionDocumentReranker.builder(decisionModel).topK(DECISION_TOP_K).build())
                .build();
        var response = chatClient(retrievalAdvisor)
                .prompt(promptRequest.userPromptText())
                .call()
                .chatClientResponse();
        return Map.of(
                "answer", String.valueOf(response.chatResponse().getResult().getOutput().getText()),
                "documents", retrievedDocuments(response).stream()
                        .map(document -> Map.of(
                                "source", sourceOf(document),
                                "text", abbreviate(document.getText()),
                                "rerankScore", String.valueOf(document.getMetadata().get(DecisionDocumentReranker.SCORE_METADATA_KEY))))
                        .toList());
    }

    /**
     * Search results without the model. Start here when answers are poor: it shows whether retrieval or generation is
     * to blame.
     */
    @PostMapping("rag-debug")
    public Map<String, Object> debugPgVectorStore(@RequestBody PromptRequest promptRequest) {
        var searchRequest = SearchRequest.builder()
                .query(promptRequest.userPromptText())
                .topK(DEFAULT_TOP_K)
                .similarityThreshold(DEFAULT_SIMILARITY_THRESHOLD)
                .build();
        var documents = pgVectorStore.similaritySearch(searchRequest);
        return Map.of("documentsCount", documents.size(), "documents", documents.stream()
                .map(document -> {
                    var description = new LinkedHashMap<String, Object>();
                    description.put("id", document.getId());
                    description.put("score", document.getScore());
                    description.put("content", abbreviate(document.getText()));
                    description.put("metadata", document.getMetadata());
                    return description;
                })
                .toList());
    }

    private Flux<String> stream(PromptRequest promptRequest, RetrievalAugmentationAdvisor retrievalAdvisor) {
        return chatClient(retrievalAdvisor)
                .prompt(promptRequest.userPromptText())
                .stream()
                .content();
    }

    private ChatClient chatClient(RetrievalAugmentationAdvisor retrievalAdvisor) {
        return ChatClient.builder(chatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .defaultAdvisors(retrievalAdvisor)
                .build();
    }

    private MultiQueryExpander queryExpander() {
        return MultiQueryExpander.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .numberOfQueries(3)
                .includeOriginal(true)
                .build();
    }

    private static VectorStoreDocumentRetriever companyDocuments(VectorStore vectorStore, int topK, double similarityThreshold) {
        return VectorStoreDocumentRetriever.builder()
                .vectorStore(vectorStore)
                .topK(topK)
                .similarityThreshold(similarityThreshold)
                // The table is shared with the other examples, so always limit the search to company documents
                .filterExpression(CompanyDocumentStore.filter(null, null))
                .build();
    }

    private static List<Document> retrievedDocuments(ChatClientResponse response) {
        return response.context().get(RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT) instanceof List<?> documents
                ? documents.stream().map(Document.class::cast).toList()
                : List.of();
    }

    private static String formatWithSources(List<Document> documents) {
        return documents.stream()
                .map(document -> "[%s]\n%s".formatted(sourceOf(document), document.getText()))
                .collect(Collectors.joining("\n\n"));
    }

    private static String sourceOf(Document document) {
        var source = String.valueOf(document.getMetadata().get(CompanyDocumentStore.SOURCE));
        var page = document.getMetadata().get(PagePdfDocumentReader.METADATA_START_PAGE_NUMBER);
        return page == null ? source : "%s, page %s".formatted(source, page);
    }

    private static double score(Document document) {
        return document.getScore() == null ? 0 : document.getScore();
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= PREVIEW_LENGTH ? text : text.substring(0, PREVIEW_LENGTH) + "...";
    }

}
