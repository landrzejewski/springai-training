package pl.training.springai.exercises.safety;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;

import java.util.List;
import java.util.Map;

public final class Guards {

    // Saved in the response context: tells the code which guard blocked the request, without revealing it to the user
    public static final String BLOCKED_BY_KEY = "safety.blockedBy";
    public static final String BLOCK_REASON_KEY = "safety.reason";

    public static final String DEFAULT_BLOCK_MESSAGE =
            "Przepraszam, nie mogę pomóc w tej sprawie. Mogę odpowiedzieć na pytania o konta, karty, kredyty, przelewy i reklamacje w Acme Bank.";

    private Guards() {
    }

    public static ChatClientResponse blocked(ChatClientRequest request, String guard, String reason, String message) {
        return blocked(request.context(), guard, reason, message);
    }

    public static ChatClientResponse blocked(Map<String, Object> context, String guard, String reason, String message) {
        return ChatClientResponse.builder()
                .chatResponse(ChatResponse.builder()
                        .generations(List.of(new Generation(new AssistantMessage(message))))
                        .build())
                .context(context)
                .context(BLOCKED_BY_KEY, guard)
                .context(BLOCK_REASON_KEY, reason)
                .build();
    }

    public static String userText(ChatClientRequest request) {
        var userMessage = request.prompt().getUserMessage();
        return userMessage == null || userMessage.getText() == null ? "" : userMessage.getText();
    }

    public static String responseText(ChatClientResponse response) {
        var chatResponse = response.chatResponse();
        if (chatResponse == null || chatResponse.getResult() == null || chatResponse.getResult().getOutput() == null) {
            return null;
        }
        return chatResponse.getResult().getOutput().getText();
    }

    public static String sessionId(ChatClientRequest request) {
        return request.context().get(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY) instanceof String sessionId ? sessionId : null;
    }

}
