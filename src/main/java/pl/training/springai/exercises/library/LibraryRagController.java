package pl.training.springai.exercises.library;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.vectorstore.filter.FilterExpressionTextParser;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.*;
import pl.training.springai.AppConfig;
import pl.training.springai.model.PromptRequest;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;

/**
 * Ćwiczenie 6, krok 5: ten sam bibliotekarz, ale z RAG "zawsze włączonym" (advisor) zamiast narzędzia.
 * <p>
 * Porównanie (log [USAGE] z UsageAdvisor):
 * <ul>
 *     <li>"Ile egzemplarzy Solaris zostało?" - advisor i tak wyszukuje i dokleja 5 opisów książek do promptu,
 *     więc prompt jest o kilkaset tokenów dłuższy, mimo że wystarczy checkAvailability. W wariancie z narzędziem
 *     model wywołuje tylko checkAvailability.</li>
 *     <li>"Poleć coś o mikroserwisach po 2015" - advisor nie zna warunku roku (filtr jest stały), więc do kontekstu
 *     trafiają też starsze książki i model musi je odfiltrować sam. Narzędzie dostaje minYear jako argument
 *     i filtruje w bazie. Za to advisor odpowiada szybciej - jedno wywołanie modelu zamiast dwóch (tool call + odpowiedź).</li>
 *     <li>"Coś podobnego do Clean Code, zarezerwuj dla Anny" - w obu wariantach potrzebne są narzędzia do dostępności
 *     i rezerwacji; w wariancie z advisorem wyszukiwanie odbywa się na całym zdaniu (razem z "zarezerwuj dla Anny"),
 *     przez co trafność jest gorsza niż przy temacie sformułowanym przez model.</li>
 * </ul>
 */
@RestController
public class LibraryRagController {

    private final ChatClient chatClient;
    private final LibraryTools libraryTools;
    private final RetrievalAugmentationAdvisor ragAdvisor;

    private final String systemPrompt;

    public LibraryRagController(ChatClient chatClient, LibraryTools libraryTools, PgVectorStore vectorStore,
                                @Value("classpath:/prompts/librarian.st") Resource librarianPrompt) throws IOException {
        this.chatClient = chatClient;
        this.libraryTools = libraryTools;
        // W tym wariancie nie ma narzędzia searchBooksByTopic - jego rolę pełni advisor
        this.systemPrompt = librarianPrompt.getContentAsString(StandardCharsets.UTF_8) + """

                Note: the searchBooksByTopic tool is not available. Catalog books related to the reader's question
                are already attached to the user message as context - treat them as the result of searchBooksByTopic.
                """;
        this.ragAdvisor = RetrievalAugmentationAdvisor.builder()
                .documentRetriever(VectorStoreDocumentRetriever.builder()
                        .vectorStore(vectorStore)
                        .topK(5)
                        .similarityThreshold(0.4)
                        .filterExpression(new FilterExpressionTextParser().parse(AppConfig.BOOK_TYPE_FILTER))
                        .build())
                // pytania o dostępność nie mają "kontekstu" w opisach książek - nie blokujemy ich
                .queryAugmenter(ContextualQueryAugmenter.builder().allowEmptyContext(true).build())
                .build();
    }

    @PostMapping("library-rag/{sessionId}")
    public Flux<String> chat(@PathVariable String sessionId,
                             @RequestBody PromptRequest promptRequest,
                             @RequestHeader(name = "X-Reader-Name", required = false) String readerName) {
        var toolContext = new HashMap<String, Object>();
        if (readerName != null && !readerName.isBlank()) {
            toolContext.put(LibraryTools.READER_CONTEXT_KEY, readerName);
        }
        return chatClient.prompt()
                .system(systemPrompt)
                .user(promptRequest.userPromptText())
                .tools(libraryTools)
                .toolContext(toolContext)
                .advisors(SessionAdvisors.session(sessionId))
                .advisors(ragAdvisor)
                .stream()
                .content();
    }

}
