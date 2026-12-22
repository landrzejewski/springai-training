package pl.training.springai.exercises.library;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.*;
import pl.training.springai.model.PromptRequest;
import reactor.core.publisher.Flux;

import java.util.HashMap;

/**
 * Ćwiczenie 3: asystent biblioteki z narzędziami i pamięcią rozmowy.
 * Ćwiczenie 6: dodatkowo wyszukiwanie semantyczne jako narzędzie (agentic RAG).
 */
@RestController
@RequestMapping("library")
public class LibraryController {

    private final ChatClient chatClient;
    private final LibraryTools libraryTools;
    private final SemanticSearchTools semanticSearchTools;

    @Value("classpath:/prompts/librarian.st")
    private Resource librarianPrompt;

    public LibraryController(ChatClient chatClient, LibraryTools libraryTools, SemanticSearchTools semanticSearchTools) {
        this.chatClient = chatClient;
        this.libraryTools = libraryTools;
        this.semanticSearchTools = semanticSearchTools;
    }

    @PostMapping("{sessionId}")
    public Flux<String> chat(@PathVariable String sessionId,
                             @RequestBody PromptRequest promptRequest,
                             @RequestHeader(name = "X-Reader-Name", required = false) String readerName) {
        var toolContext = new HashMap<String, Object>();
        if (readerName != null && !readerName.isBlank()) {
            toolContext.put(LibraryTools.READER_CONTEXT_KEY, readerName);
        }
        return chatClient.prompt()
                .system(librarianPrompt)
                .user(promptRequest.userPromptText())
                .tools(libraryTools, semanticSearchTools)
                .toolContext(toolContext)
                .advisors(SessionAdvisors.session(sessionId))
                .stream()
                .content();
    }

}
