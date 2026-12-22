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
import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.List;

public class TimestampAdvisor implements CallAdvisor, StreamAdvisor {

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest chatClientRequest, CallAdvisorChain callAdvisorChain) {
        var response = callAdvisorChain.nextCall(chatClientRequest);
        var originalText = response.chatResponse().getResult().getOutput().getText();
        var modifiedText = originalText + "\n Response timestamp: " + Instant.now();
        var assistantMessage = new AssistantMessage(modifiedText);
        var newResponse = ChatResponse.builder()
                .generations(List.of(new Generation(assistantMessage)))
                .build();
        return response.mutate().chatResponse(newResponse).build();
    }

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
        return 0;
    }

}
