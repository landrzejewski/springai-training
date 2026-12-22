package pl.training.springai.advisor;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.session.advisor.SessionTurnAdvisor;
import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Simplest example of modifying a response: adds the time to the answer.
 */
public class TimestampAdvisor implements CallAdvisor, StreamAdvisor {

    // Outside the session turn, so the timestamp is shown to the user but not stored in the conversation history
    public static final int ORDER = SessionTurnAdvisor.DEFAULT_ORDER - 150;

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest chatClientRequest, CallAdvisorChain callAdvisorChain) {
        var response = callAdvisorChain.nextCall(chatClientRequest);
        var chatResponse = response.chatResponse();
        if (chatResponse == null || chatResponse.getResult() == null) {
            return response;
        }
        var result = chatResponse.getResult();
        var originalText = Objects.requireNonNullElse(result.getOutput().getText(), "");
        var modifiedText = originalText + "\nResponse timestamp: " + Instant.now();
        // Responses are immutable: build modified copies and keep the original metadata (usage, model, finish reason)
        var assistantMessage = result.getOutput().mutate().content(modifiedText).build();
        var newResponse = ChatResponse.builder()
                .from(chatResponse)
                .generations(List.of(new Generation(assistantMessage, result.getMetadata())))
                .build();
        return response.mutate().chatResponse(newResponse).build();
    }

    /**
     * Appending needs no buffering: the timestamp is simply one more chunk after the model has finished.
     */
    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest chatClientRequest, StreamAdvisorChain streamAdvisorChain) {
        return streamAdvisorChain.nextStream(chatClientRequest)
                .concatWith(Flux.defer(() -> Flux.just(timestampChunk())));
    }

    private ChatClientResponse timestampChunk() {
        var assistantMessage = new AssistantMessage("\nResponse timestamp: " + Instant.now());
        return ChatClientResponse.builder()
                .chatResponse(ChatResponse.builder()
                        .generations(List.of(new Generation(assistantMessage)))
                        .build())
                .build();
    }

    @Override
    public String getName() {
        return TimestampAdvisor.class.getSimpleName();
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

}
