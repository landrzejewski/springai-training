package pl.training.springai.exercises.mcp;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema.GetPromptRequest;
import io.modelcontextprotocol.spec.McpSchema.PromptMessage;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceRequest;
import io.modelcontextprotocol.spec.McpSchema.Role;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.TextResourceContents;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import pl.training.springai.exercises.advisor.UsageAdvisor;
import pl.training.springai.model.PromptRequest;
import reactor.core.publisher.Flux;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Librarian working on tools, resources and prompts of the library MCP server.
 * Requires the {@code mcp-library} (HTTP) or {@code mcp-library-stdio} profile.
 */
@RestController
@RequestMapping("mcp-library")
public class McpLibraryController {

    private static final String READER_META_KEY = "readerName";

    private static final String SYSTEM_PROMPT = """
            You are a polite librarian at a city library.
            - Answer ONLY on the basis of data returned by the library tools. Never invent titles, authors or numbers of copies.
            - Use searchBooks to find books, checkAvailability before every reservation, reserveBook to reserve.
            - Never reserve a book without available copies; suggest an available alternative from the tool results instead.
            - After a successful reservation always give the reservation number.
            - Answer in the language of the reader's question.""";

    private final ChatClient chatClient;
    private final ChatClient statelessChatClient;
    private final ObjectProvider<List<McpSyncClient>> mcpSyncClients;
    private final String connectionName;
    private volatile ToolCallbackProvider libraryTools;

    public McpLibraryController(OpenAiChatModel chatModel, SessionService sessionService,
                                ObjectProvider<List<McpSyncClient>> mcpSyncClients,
                                @Value("${mcp-library.connection-name:library}") String connectionName) {
        this.mcpSyncClients = mcpSyncClients;
        this.connectionName = connectionName;
        this.chatClient = ChatClient.builder(chatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .defaultAdvisors(spec -> spec
                        .advisors(SessionAdvisors.builder(sessionService).build())
                        .advisors(new UsageAdvisor()))
                .build();
        this.statelessChatClient = ChatClient.builder(chatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .defaultAdvisors(new UsageAdvisor())
                .build();
    }

    @PostMapping("{sessionId}")
    public Flux<String> chat(@PathVariable String sessionId,
                             @RequestBody PromptRequest promptRequest,
                             @RequestHeader(name = "X-Reader-Name", required = false) String readerName) {
        return chatClient.prompt()
                .user(promptRequest.userPromptText())
                .tools(libraryTools())
                .toolContext(readerContext(readerName))
                .advisors(SessionAdvisors.session("mcp-library:" + sessionId))
                .stream()
                .content();
    }

    /**
     * A resource is read directly by the application, without the model.
     */
    @GetMapping(value = "catalog", produces = MediaType.APPLICATION_JSON_VALUE)
    public String catalog() {
        var result = libraryClient().readResource(new ReadResourceRequest("library://catalog"));
        return result.contents().stream()
                .filter(TextResourceContents.class::isInstance)
                .map(contents -> ((TextResourceContents) contents).text())
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_GATEWAY, "library://catalog returned no text content"));
    }

    /**
     * The prompt comes from the server, which knows best how to use its own tools.
     */
    @PostMapping("recommend")
    public String recommend(@RequestBody RecommendRequest request,
                            @RequestHeader(name = "X-Reader-Name", required = false) String readerName) {
        var arguments = new HashMap<String, Object>();
        arguments.put("genre", request.genre());
        if (request.readerAge() != null) {
            arguments.put("readerAge", request.readerAge().toString());
        }
        var prompt = libraryClient().getPrompt(new GetPromptRequest("recommend-books", arguments));
        var messages = prompt.messages().stream()
                .map(this::toSpringAiMessage)
                .toList();
        return statelessChatClient.prompt()
                .messages(messages)
                .tools(libraryTools())
                .toolContext(readerContext(readerName))
                .call()
                .content();
    }

    /**
     * Created on first use, because listing the tools needs a working connection. Contains only the tools of this
     * server.
     */
    private ToolCallbackProvider libraryTools() {
        if (libraryTools == null) {
            libraryTools = SyncMcpToolCallbackProvider.builder()
                    .mcpClients(libraryClient())
                    .build();
        }
        return libraryTools;
    }

    private McpSyncClient libraryClient() {
        var suffix = " - " + connectionName;
        var clients = mcpSyncClients.getIfAvailable(List::of);
        return clients.stream()
                .filter(client -> client.getClientInfo().name().endsWith(suffix))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "No MCP connection named '%s'. Available: %s. Run the app with the mcp-library or mcp-library-stdio profile."
                                .formatted(connectionName, clients.stream()
                                        .map(client -> client.getClientInfo().name())
                                        .collect(Collectors.joining(", ")))));
    }

    /**
     * The tool context is sent to the MCP server as {@code _meta}, outside the arguments chosen by the model.
     */
    private Map<String, Object> readerContext(String readerName) {
        return readerName == null || readerName.isBlank() ? Map.of() : Map.of(READER_META_KEY, readerName.trim());
    }

    private Message toSpringAiMessage(PromptMessage message) {
        var text = message.content() instanceof TextContent textContent ? textContent.text() : "";
        return message.role() == Role.ASSISTANT ? new AssistantMessage(text) : new UserMessage(text);
    }

}
