package pl.training.springai.exercises.library;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.*;
import pl.training.springai.AppConfig;
import pl.training.springai.model.PromptRequest;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("library")
public class LibraryController {

    private final ChatClient chatClient;
    private final LibraryTools libraryTools;
    private final SemanticSearchTools semanticSearchTools;

    @Value("classpath:/prompts/librarian.st")
    private Resource librarianPrompt;

    public LibraryController(@Qualifier(AppConfig.SESSION_CHAT_CLIENT) ChatClient chatClient,
                             LibraryTools libraryTools, SemanticSearchTools semanticSearchTools) {
        this.chatClient = chatClient;
        this.libraryTools = libraryTools;
        this.semanticSearchTools = semanticSearchTools;
    }

    @PostMapping("{sessionId}")
    public Flux<String> chat(@PathVariable String sessionId,
                             @RequestBody PromptRequest promptRequest,
                             @RequestHeader(name = "X-Reader-Name", required = false) String readerName) {
        return chatClient.prompt()
                .system(librarianPrompt)
                .user(promptRequest.userPromptText())
                .tools(libraryTools, semanticSearchTools)
                .toolContext(LibraryTools.contextFor(sessionId, readerName))
                .advisors(SessionAdvisors.session("library:" + sessionId))
                .stream()
                .content();
    }

}
