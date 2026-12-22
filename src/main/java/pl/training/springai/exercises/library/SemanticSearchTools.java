package pl.training.springai.exercises.library;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.preretrieval.query.expansion.MultiQueryExpander;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.filter.FilterExpressionTextParser;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pl.training.springai.AppConfig;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/**
 * Ćwiczenie 6: wyszukiwanie semantyczne jako narzędzie (agentic RAG) - model sam decyduje, czy go użyć.
 */
@Component
public class SemanticSearchTools {

    private static final Logger LOGGER = LoggerFactory.getLogger(SemanticSearchTools.class);
    private static final int TOP_K = 5;
    private static final double SIMILARITY_THRESHOLD = 0.4;
    private static final int EXCERPT_LENGTH = 200;

    private final PgVectorStore vectorStore;
    private final ChatModel chatModel;
    private final boolean expandQueries;

    public SemanticSearchTools(PgVectorStore vectorStore, ChatModel chatModel,
                               @Value("${library.semantic-search.expand-queries:false}") boolean expandQueries) {
        this.vectorStore = vectorStore;
        this.chatModel = chatModel;
        this.expandQueries = expandQueries;
    }

    @Tool(description = """
            Semantic search in the library catalog by the MEANING of book descriptions.
            Use when the user asks for books about a topic or theme, asks for a recommendation,
            or wants something similar to a given book (pass that book's subject as the topic).
            Do NOT use it for questions about a specific author (use findBooksByAuthor),
            publication years only (use findBooksByYearRange) or availability of a known title (use checkAvailability).
            Returns the best matching books with a similarity score (0-1, higher is better).""")
    public BookSearchResult searchBooksByTopic(
            @ToolParam(description = "Topic, theme or description of the wanted book, e.g. 'distributed systems design' or 'stories about robots'")
            String topic,
            @ToolParam(required = false, description = """
                    Optional exact genre filter. One of: Programming, Architecture, DevOps, Science Fiction, Fantasy,
                    Literary Fiction, Historical Fiction, Horror, Dystopia, Satire, Crime. Omit if the user did not ask for a genre.""")
            String genre,
            @ToolParam(required = false, description = "Optional minimal publication year (inclusive), e.g. 2015 for 'published after 2015'")
            Integer minYear) {
        LOGGER.info("[TOOL] searchBooksByTopic(topic={}, genre={}, minYear={})", topic, genre, minYear);
        var queries = expandQueries ? expand(topic) : List.of(topic);
        var filter = buildFilterExpression(genre, minYear);
        // Wiele zapytań (dla chętnych): łączymy wyniki bez duplikatów, zostawiając najwyższy score danego tytułu
        var bestByTitle = new LinkedHashMap<String, BookMatch>();
        queries.stream()
                .flatMap(query -> search(query, filter).stream())
                .map(this::toBookMatch)
                .forEach(match -> bestByTitle.merge(match.title(), match,
                        (first, second) -> score(first) >= score(second) ? first : second));
        var matches = bestByTitle.values().stream()
                .sorted(Comparator.comparingDouble(SemanticSearchTools::score).reversed())
                .limit(TOP_K)
                .toList();
        LOGGER.info("[TOOL] searchBooksByTopic -> {}", matches.stream().map(BookMatch::title).toList());
        return matches.isEmpty()
                ? new BookSearchResult(matches, "No books in the library catalog match this topic and filters. Do not recommend any other books.")
                : new BookSearchResult(matches, "Found %d matching books.".formatted(matches.size()));
    }

    private List<Document> search(String query, String filter) {
        return vectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(TOP_K)
                .similarityThreshold(SIMILARITY_THRESHOLD)
                .filterExpression(new FilterExpressionTextParser().parse(filter))
                .build());
    }

    /*
     Dla chętnych: MultiQueryExpander generuje kilka sformułowań zapytania (dodatkowe wywołanie modelu przy każdym
     użyciu narzędzia + N wyszukiwań). Zwykle poprawia trafność dla krótkich, ogólnych pytań ("coś o mikroserwisach"),
     ale wydłuża czas odpowiedzi. Włączenie: library.semantic-search.expand-queries=true
     */
    private List<String> expand(String topic) {
        return MultiQueryExpander.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .numberOfQueries(3)
                .includeOriginal(true)
                .build()
                .expand(new Query(topic))
                .stream()
                .map(Query::text)
                .toList();
    }

    // Na wzór RagController.buildFilterExpression, zawsze zawężone do książek (type == 'book')
    private String buildFilterExpression(String genre, Integer minYear) {
        var conditions = new ArrayList<String>();
        conditions.add(AppConfig.BOOK_TYPE_FILTER);
        if (genre != null && !genre.isBlank()) {
            conditions.add("genre == '%s'".formatted(genre.replace("'", "")));
        }
        if (minYear != null) {
            conditions.add("year >= %d".formatted(minYear));
        }
        return String.join(" && ", conditions);
    }

    private BookMatch toBookMatch(Document document) {
        var metadata = document.getMetadata();
        var year = metadata.get("year") instanceof Number number ? number.intValue() : null;
        return new BookMatch(
                Objects.toString(metadata.get("title"), null),
                Objects.toString(metadata.get("author"), null),
                year,
                Objects.toString(metadata.get("genre"), null),
                excerpt(document.getText()),
                document.getScore());
    }

    private String excerpt(String text) {
        var start = text.indexOf("description: ");
        var description = start >= 0 ? text.substring(start + "description: ".length()) : text;
        return description.length() <= EXCERPT_LENGTH ? description : description.substring(0, EXCERPT_LENGTH) + "...";
    }

    private static double score(BookMatch match) {
        return match.score() == null ? 0 : match.score();
    }

}
