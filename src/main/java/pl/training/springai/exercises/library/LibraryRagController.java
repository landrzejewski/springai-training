package pl.training.springai.exercises.library;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.vectorstore.filter.FilterExpressionTextParser;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.*;
import pl.training.springai.AppConfig;
import pl.training.springai.model.PromptRequest;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The same librarian with RAG instead of a search tool: books are added to every question, also when they are not
 * needed.
 */
@RestController
public class LibraryRagController {

    private final ChatClient chatClient;
    private final LibraryTools libraryTools;
    private final RetrievalAugmentationAdvisor ragAdvisor;

    private final String systemPrompt;

    public LibraryRagController(@Qualifier(AppConfig.SESSION_CHAT_CLIENT) ChatClient chatClient,
                                LibraryTools libraryTools, PgVectorStore vectorStore,
                                @Value("classpath:/prompts/librarian.st") Resource librarianPrompt) throws IOException {
        this.chatClient = chatClient;
        this.libraryTools = libraryTools;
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
                // Without matching books the question goes on unchanged, because it may be about a reservation handled
                // by the tools
                .queryAugmenter(ContextualQueryAugmenter.builder().allowEmptyContext(true).build())
                .build();
    }

    @PostMapping("library-rag/{sessionId}")
    public Flux<String> chat(@PathVariable String sessionId,
                             @RequestBody PromptRequest promptRequest,
                             @RequestHeader(name = "X-Reader-Name", required = false) String readerName) {
        return chatClient.prompt()
                .system(systemPrompt)
                .user(promptRequest.userPromptText())
                .tools(libraryTools)
                .toolContext(LibraryTools.contextFor(sessionId, readerName))
                .advisors(SessionAdvisors.session("library-rag:" + sessionId))
                .advisors(ragAdvisor)
                .stream()
                .content();
    }

}
