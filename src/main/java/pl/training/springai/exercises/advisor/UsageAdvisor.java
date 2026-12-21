package pl.training.springai.exercises.advisor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import reactor.core.publisher.Flux;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Ćwiczenie 2: loguje czas zapytania i zużycie tokenów.
 */
public class UsageAdvisor implements CallAdvisor, StreamAdvisor {

    private static final Logger LOGGER = LoggerFactory.getLogger(UsageAdvisor.class);

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest chatClientRequest, CallAdvisorChain callAdvisorChain) {
        var start = System.nanoTime();
        var response = callAdvisorChain.nextCall(chatClientRequest);
        log(start, extractUsage(response));
        return response;
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest chatClientRequest, StreamAdvisorChain streamAdvisorChain) {
        return Flux.defer(() -> {
            var usage = new AtomicReference<Usage>();
            var start = System.nanoTime();
            return streamAdvisorChain.nextStream(chatClientRequest)
                    .doOnNext(response -> {
                        var chunkUsage = extractUsage(response);
                        if (chunkUsage != null && chunkUsage.getTotalTokens() != null && chunkUsage.getTotalTokens() > 0) {
                            usage.set(chunkUsage);
                        }
                    })
                    .doOnComplete(() -> log(start, usage.get()));
        });
    }

    private Usage extractUsage(ChatClientResponse response) {
        if (response == null || response.chatResponse() == null || response.chatResponse().getMetadata() == null) {
            return null;
        }
        return response.chatResponse().getMetadata().getUsage();
    }

    private void log(long start, Usage usage) {
        var durationMs = (System.nanoTime() - start) / 1_000_000;
        if (usage == null) {
            LOGGER.info("[USAGE] {} ms, usage not available", durationMs);
        } else {
            LOGGER.info("[USAGE] {} ms, prompt={}, completion={}, total={}",
                    durationMs, usage.getPromptTokens(), usage.getCompletionTokens(), usage.getTotalTokens());
        }
    }

    @Override
    public String getName() {
        return UsageAdvisor.class.getSimpleName();
    }

    /*
     Blisko modelu (duży order), żeby mierzyć czas samego wywołania modelu i widzieć oryginalne metadane,
     zanim inne advisory (np. TimestampAdvisor) podmienią ChatResponse.
     */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 100;
    }

}
