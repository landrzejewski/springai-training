package pl.training.springai.controller;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallDecision;
import org.springframework.ai.model.tool.ToolCallDecisions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import pl.training.springai.model.PromptRequest;
import pl.training.springai.tools.BankTools;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

/**
 * Human in the loop: a tool marked with {@code requiresConfirmation} is not executed until the user approves it.
 * The first request returns a {@code pendingId}, the second one passes the decision and resumes the conversation.
 */
@RestController
@RequestMapping("tools/confirmation")
public class ToolConfirmationController {

    private final BankTools bankTools = new BankTools();
    // In memory for simplicity; a real application needs a durable store with expiry and a check of who approves
    private final Map<String, PendingApproval> pendingApprovals = new ConcurrentHashMap<>();
    private final ChatClient chatClient;
    private final ToolCallingManager toolCallingManager;

    public ToolConfirmationController(OpenAiChatModel chatModel, ToolCallingManager toolCallingManager) {
        this.chatClient = ChatClient.builder(chatModel)
                .defaultSystem("You are a banking assistant. Use the tools to check balances and make transfers.")
                .defaultTools(bankTools)
                .build();
        this.toolCallingManager = toolCallingManager;
    }

    @PostMapping
    public ConfirmationResponse ask(@RequestBody PromptRequest promptRequest) {
        return send(List.of(new UserMessage(promptRequest.userPromptText())));
    }

    @PostMapping("{pendingId}")
    public ConfirmationResponse decide(@PathVariable String pendingId,
                                       @RequestParam boolean approve,
                                       @RequestParam(defaultValue = "The user rejected this operation.") String reason) {
        // remove() instead of get(): a decision can be used only once, so a repeated request does not repeat the
        // transfer
        var approval = pendingApprovals.remove(pendingId);
        if (approval == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No pending approval " + pendingId);
        }
        var awaiting = ToolCallDecisions.awaitingDecision(approval.reply());
        // One tool that needs confirmation pauses the whole batch, and every call in it needs a decision.
        // The calls that need no confirmation are allowed automatically.
        var decisions = ToolCallDecisions.toolCallKeys(approval.reply().getResult().getOutput()).stream()
                .map(key -> approve || !awaiting.contains(key) ? ToolCallDecision.allow(key) : ToolCallDecision.deny(key, reason))
                .toList();
        // Outside ChatClient the manager looks for the tools in the prompt options
        var options = ToolCallingChatOptions.builder()
                .toolCallbacks(ToolCallbacks.from(bankTools))
                .build();
        var result = toolCallingManager.executeToolCalls(new Prompt(approval.messages(), options), approval.reply(),
                new ToolCallDecisions(decisions));
        return send(result.conversationHistory());
    }

    private ConfirmationResponse send(List<Message> messages) {
        var response = chatClient.prompt()
                .messages(messages)
                .call()
                .chatResponse();
        if (!ToolCallDecisions.isAwaitingDecision(response)) {
            return new ConfirmationResponse(response.getResult().getOutput().getText(), null, null);
        }
        var pendingId = UUID.randomUUID().toString();
        pendingApprovals.put(pendingId, new PendingApproval(messages, response));
        return new ConfirmationResponse(null, pendingId, describeToolCalls(response));
    }

    private static List<PendingToolCall> describeToolCalls(ChatResponse response) {
        var reply = response.getResult().getOutput();
        var keys = ToolCallDecisions.toolCallKeys(reply);
        var awaiting = ToolCallDecisions.awaitingDecision(response);
        return IntStream.range(0, keys.size())
                .mapToObj(index -> {
                    var toolCall = reply.getToolCalls().get(index);
                    return new PendingToolCall(toolCall.name(), toolCall.arguments(), awaiting.contains(keys.get(index)));
                })
                .toList();
    }

    private record PendingApproval(List<Message> messages, ChatResponse reply) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ConfirmationResponse(String answer, String pendingId, List<PendingToolCall> toolCalls) {
    }

    public record PendingToolCall(String tool, String arguments, boolean requiresConfirmation) {
    }

}
