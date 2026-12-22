package pl.training.springai.mcp;
import io.modelcontextprotocol.spec.McpSchema.CreateMessageRequest;
import io.modelcontextprotocol.spec.McpSchema.CreateMessageResult;
import io.modelcontextprotocol.spec.McpSchema.ElicitRequest;
import io.modelcontextprotocol.spec.McpSchema.ElicitResult;
import io.modelcontextprotocol.spec.McpSchema.LoggingMessageNotification;
import io.modelcontextprotocol.spec.McpSchema.ProgressNotification;
import io.modelcontextprotocol.spec.McpSchema.Role;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.mcp.annotation.McpElicitation;
import org.springframework.ai.mcp.annotation.McpLogging;
import org.springframework.ai.mcp.annotation.McpProgress;
import org.springframework.ai.mcp.annotation.McpSampling;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.stream.Collectors;

/**
 * Client side of MCP: requests and notifications sent by the server while one of its tools is running.
 * The methods are bound to a connection by its name ({@code clients}), as defined in application.yml.
 */
@Component
public class McpClientHandlers {

    public static final String CONNECTION = "mcp-server";

    private static final String DEFAULT_SYSTEM_PROMPT = "You are a helpful assistant.";

    private final OpenAiChatModel chatModel;
    private final LinkedBlockingQueue<String> events = new LinkedBlockingQueue<>();

    public McpClientHandlers(OpenAiChatModel chatModel) {
        this.chatModel = chatModel;
    }

    /**
     * Sampling: the server asks for a completion from the client's model, so it needs no model or API key of its own.
     */
    @McpSampling(clients = CONNECTION)
    public CreateMessageResult sampling(CreateMessageRequest request) {
        var prompt = request.messages().stream()
                .map(message -> message.content() instanceof TextContent text ? text.text() : "")
                .collect(Collectors.joining("\n"));
        events.add("sampling: " + prompt);
        var answer = ChatClient.create(chatModel).prompt()
                .system(request.systemPrompt() == null ? DEFAULT_SYSTEM_PROMPT : request.systemPrompt())
                .user(prompt)
                .call()
                .content();
        return CreateMessageResult.builder()
                .role(Role.ASSISTANT)
                .content(new TextContent(String.valueOf(answer)))
                .model(chatModel.getOptions().getModel())
                .build();
    }

    /**
     * Elicitation: the server asks the user for missing data. Accepted automatically here to keep the example simple;
     * a real client must show the question to the user.
     */
    @McpElicitation(clients = CONNECTION)
    public ElicitResult elicitation(ElicitRequest request) {
        events.add("elicitation: " + request.message());
        return new ElicitResult(ElicitResult.Action.ACCEPT,
                Map.of("audience", "Spring AI training participants", "includeExamples", true));
    }

    /**
     * Sent only when the tool was called with a {@code progressToken}.
     */
    @McpProgress(clients = CONNECTION)
    public void progress(ProgressNotification notification) {
        events.add("progress: %s/%s %s".formatted(notification.progress(), notification.total(), notification.message()));
    }

    @McpLogging(clients = CONNECTION)
    public void logging(LoggingMessageNotification notification) {
        events.add("log [%s]: %s".formatted(notification.level(), notification.data()));
    }

    public List<String> drainEvents() {
        var drained = new ArrayList<String>();
        events.drainTo(drained);
        return drained;
    }

}
