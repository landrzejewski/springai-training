package pl.training.springai.advisor;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Helpers shared by the advisors in this package.
 */
final class AdvisorResponses {

    private AdvisorResponses() {
    }

    static String text(ChatClientResponse response) {
        var chatResponse = response.chatResponse();
        if (chatResponse == null) {
            return "";
        }
        return chatResponse.getResults().stream()
                .map(generation -> generation.getOutput().getText())
                .filter(Objects::nonNull)
                .collect(Collectors.joining("\n"));
    }

    static String text(List<ChatClientResponse> chunks) {
        return chunks.stream()
                .map(AdvisorResponses::text)
                .collect(Collectors.joining());
    }

    /**
     * Builds a response without calling the model. Returning it instead of {@code chain.nextCall()} is how a guardrail
     * blocks a request; the request context is kept, so that outer advisors still find their data.
     */
    static ChatClientResponse withMessage(ChatClientRequest request, String message) {
        return ChatClientResponse.builder()
                .chatResponse(ChatResponse.builder()
                        .generations(List.of(new Generation(new AssistantMessage(message))))
                        .build())
                .context(request.context())
                .build();
    }

}
