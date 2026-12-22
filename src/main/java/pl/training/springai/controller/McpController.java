package pl.training.springai.controller;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import pl.training.springai.mcp.McpClientHandlers;
import pl.training.springai.model.PromptRequest;
import reactor.core.publisher.Flux;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * MCP client: tools, resources, prompts and completion offered by an external server.
 * Connections exist only in the {@code mcp-client*} profiles. The beans are read through {@code ObjectProvider}, so the
 * application also starts without them and the endpoints then answer 503.
 */
@RestController
public class McpController {

    private static final Logger LOGGER = LoggerFactory.getLogger(McpController.class);
    private static final String CODE_REVIEW_PROMPT = "code-review";

    private final ChatClient chatClient;
    private final ObjectProvider<ToolCallbackProvider> toolCallbackProvider;
    private final ObjectProvider<List<McpSyncClient>> mcpSyncClients;
    private final McpClientHandlers clientHandlers;

    public McpController(ChatClient chatClient, ObjectProvider<ToolCallbackProvider> toolCallbackProvider,
                         ObjectProvider<List<McpSyncClient>> mcpSyncClients, McpClientHandlers clientHandlers) {
        this.chatClient = chatClient;
        this.toolCallbackProvider = toolCallbackProvider;
        this.mcpSyncClients = mcpSyncClients;
        this.clientHandlers = clientHandlers;
    }

    /**
     * Tools from MCP servers are passed to the model in exactly the same way as local ones.
     */
    @PostMapping("mcp-client")
    public Flux<String> mcpClient(@RequestBody PromptRequest promptRequest) {
        var providers = toolCallbackProvider.stream().toList();
        providers.stream()
                .flatMap(provider -> Arrays.stream(provider.getToolCallbacks()))
                .map(ToolCallback::getToolDefinition)
                .forEach(definition -> LOGGER.info("MCP tool: {} - {}", definition.name(), definition.description()));

        return chatClient.prompt(promptRequest.userPromptText())
                .tools(providers)
                .stream()
                .content();
    }

    @GetMapping("mcp/server")
    public Map<String, Object> server() {
        var client = mcpServerClient();
        var result = new LinkedHashMap<String, Object>();
        result.put("server", client.getServerInfo());
        result.put("tools", client.listTools().tools().stream().map(McpSchema.Tool::name).toList());
        result.put("resources", client.listResources().resources().stream().map(McpSchema.Resource::uri).toList());
        result.put("resourceTemplates", client.listResourceTemplates().resourceTemplates().stream()
                .map(McpSchema.ResourceTemplate::uriTemplate)
                .toList());
        result.put("prompts", client.listPrompts().prompts().stream().map(McpSchema.Prompt::name).toList());
        return result;
    }

    /**
     * Unlike tools, resources are chosen by the application and not by the model.
     */
    @PostMapping("mcp/resource")
    public Map<String, Object> resource(@RequestParam String uri, @RequestBody PromptRequest promptRequest) {
        var content = mcpServerClient().readResource(new McpSchema.ReadResourceRequest(uri)).contents().stream()
                .filter(McpSchema.TextResourceContents.class::isInstance)
                .map(contents -> ((McpSchema.TextResourceContents) contents).text())
                .collect(Collectors.joining("\n"));
        var answer = chatClient.prompt()
                .system("Answer using only this material:\n" + content)
                .user(promptRequest.userPromptText())
                .call()
                .content();
        return Map.of("resource", content, "answer", String.valueOf(answer));
    }

    @GetMapping("mcp/prompt/code-review/languages")
    public List<String> completeLanguage(@RequestParam(defaultValue = "") String prefix) {
        return mcpServerClient().completeCompletion(new McpSchema.CompleteRequest(
                        new McpSchema.PromptReference(CODE_REVIEW_PROMPT),
                        new McpSchema.CompleteRequest.CompleteArgument("language", prefix)))
                .completion()
                .values();
    }

    @PostMapping(value = "mcp/prompt/code-review", consumes = MediaType.TEXT_PLAIN_VALUE)
    public String codeReview(@RequestParam(defaultValue = "java") String language, @RequestBody String code) {
        var prompt = mcpServerClient().getPrompt(new McpSchema.GetPromptRequest(CODE_REVIEW_PROMPT,
                Map.of("language", language, "code", code)));
        return chatClient.prompt()
                .user(prompt.messages().stream()
                        .map(message -> textOf(message.content()))
                        .collect(Collectors.joining("\n")))
                .call()
                .content();
    }

    /**
     * Calls a tool that talks back to the client (logging, progress, elicitation, sampling) and returns the collected
     * events. Synchronized, because all requests share one event queue.
     */
    @PostMapping("mcp/report")
    public synchronized Map<String, Object> report(@RequestParam(defaultValue = "RAG") String topic) {
        var client = mcpServerClient();
        clientHandlers.drainEvents();
        var request = new McpSchema.CallToolRequest("generateTrainingReport", Map.of("topic", topic),
                // Goes to _meta of the request; without this token the server does not report progress
                Map.of("progressToken", UUID.randomUUID().toString()));
        var report = client.callTool(request).content().stream()
                .map(McpController::textOf)
                .collect(Collectors.joining("\n"));
        return Map.of("report", report, "events", clientHandlers.drainEvents());
    }

    private McpSyncClient mcpServerClient() {
        return mcpSyncClients.getIfAvailable(List::of).stream()
                // Client names have the form "<application> - <connection name>"
                .filter(client -> client.getClientInfo().name().endsWith(" - " + McpClientHandlers.CONNECTION))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "No MCP connection named '%s'. Run the app with the mcp-client or mcp-client-stdio profile."
                                .formatted(McpClientHandlers.CONNECTION)));
    }

    private static String textOf(McpSchema.Content content) {
        return content instanceof McpSchema.TextContent textContent ? textContent.text() : "";
    }

}
