package pl.training.springai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.session.EventQuery;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.compaction.ChatModelSummarizer;
import org.springframework.ai.session.compaction.TurnCountTrigger;
import org.springframework.ai.session.compaction.WindowCompactionStrategy;
import org.springframework.ai.session.tool.SessionRecallTools;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import pl.training.springai.model.PromptRequest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Session memory with compaction: older turns are replaced by a summary, so a long conversation still fits in the
 * prompt. The original events stay in the database and the model can search them with a tool.
 */
@RestController
@RequestMapping("sessions")
public class SessionController {

    private static final int COMPACT_AFTER_TURNS = 3;
    private static final int TURNS_KEPT_VERBATIM = 2;

    private static final String SYSTEM_PROMPT = """
            You are a helpful assistant. Parts of a long conversation may have been compacted.
            When the user refers to something you no longer see in the conversation, call conversation_search
            with a few keywords before answering. Never guess.""";

    private final SessionService sessionService;
    private final ChatModelSummarizer summarizer;
    private final ChatClient chatClient;

    public SessionController(OpenAiChatModel chatModel, SessionService sessionService) {
        this.sessionService = sessionService;
        this.summarizer = ChatModelSummarizer.builder(chatModel)
                // The summarizer calls the model directly, where options replace the defaults instead of being merged
                // with them. Hence a modified copy of the model's own options.
                .chatOptions(chatModel.getOptions().mutate().temperature(0.0).build())
                .build();
        this.chatClient = ChatClient.builder(chatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .defaultAdvisors(SessionAdvisors.builder(sessionService)
                        // After more than COMPACT_AFTER_TURNS turns summarize the conversation, but keep the newest
                        // turns word for word
                        .compaction(new TurnCountTrigger(COMPACT_AFTER_TURNS), compactionStrategy(TURNS_KEPT_VERBATIM))
                        // Tells the recall tool which session to search; the model never sees or chooses the id
                        .sessionIdInToolContext(true)
                        .build())
                .defaultTools(SessionRecallTools.builder(sessionService).build())
                .build();
    }

    @PostMapping("{sessionId}/chat")
    public String chat(@PathVariable String sessionId, @RequestBody PromptRequest promptRequest) {
        return chatClient.prompt()
                .user(promptRequest.userPromptText())
                .advisors(SessionAdvisors.session(sessionId))
                .call()
                .content();
    }

    /**
     * {@code events} is the full history, {@code activeMessages} is what the model gets after compaction.
     */
    @GetMapping("{sessionId}")
    public Map<String, Object> session(@PathVariable String sessionId) {
        var session = findSession(sessionId);
        var result = new LinkedHashMap<String, Object>();
        result.put("id", session.id());
        result.put("createdAt", session.createdAt());
        result.put("expiresAt", session.expiresAt());
        result.put("events", sessionService.getEvents(sessionId).stream().map(this::describe).toList());
        result.put("activeMessages", sessionService.getActiveMessages(sessionId).stream()
                .map(message -> message.getMessageType() + ": " + message.getText())
                .toList());
        return result;
    }

    @PostMapping("{sessionId}/compact")
    public Map<String, Object> compact(@PathVariable String sessionId, @RequestParam(defaultValue = "1") int keepTurns) {
        findSession(sessionId);
        // The trigger always returns true: compaction on demand, regardless of the number of turns
        var result = sessionService.compact(sessionId, _ -> true, compactionStrategy(keepTurns));
        return Map.of(
                "unchanged", result.isUnchanged(),
                "coveredEvents", result.coveredEventCount(),
                "preservedEvents", result.preservedEvents().size(),
                "tokensEstimatedSaved", result.tokensEstimatedSaved(),
                "summary", result.summary().stream().map(message -> String.valueOf(message.getText())).toList());
    }

    @GetMapping("{sessionId}/search")
    public List<Map<String, Object>> search(@PathVariable String sessionId,
                                            @RequestParam List<String> keywords,
                                            @RequestParam(defaultValue = "ANY") EventQuery.MatchMode match) {
        findSession(sessionId);
        var query = EventQuery.builder()
                .keywords(keywords)
                .matchMode(match)
                .build();
        return sessionService.searchEvents(sessionId, query).stream()
                .map(this::describe)
                .toList();
    }

    @DeleteMapping("{sessionId}")
    public void delete(@PathVariable String sessionId) {
        sessionService.delete(sessionId);
    }

    private WindowCompactionStrategy compactionStrategy(int turnsToKeep) {
        return WindowCompactionStrategy.builder()
                .lastTurns(turnsToKeep)
                .summarizer(summarizer)
                .build();
    }

    private Session findSession(String sessionId) {
        var session = sessionService.findById(sessionId);
        if (session == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No session " + sessionId);
        }
        return session;
    }

    private Map<String, Object> describe(SessionEvent event) {
        var result = new LinkedHashMap<String, Object>();
        result.put("type", event.getType().name());
        result.put("timestamp", event.getTimestamp());
        result.put("synthetic", event.isSynthetic());
        if (event.hasMessage()) {
            result.put("messageType", event.getMessageType());
            result.put("text", event.getMessage().getText());
            result.put("toolCalls", event.hasToolCalls());
        } else {
            result.put("payload", event.getPayload());
        }
        return result;
    }

}
