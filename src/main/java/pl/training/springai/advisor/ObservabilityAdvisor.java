package pl.training.springai.advisor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.SystemMessage;
import reactor.core.publisher.Flux;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Logs what goes to the model and what comes back. It shows where the data lives in the API; in production use the
 * built-in Micrometer observations instead (see the {@code observability} profile).
 */
public class ObservabilityAdvisor implements CallAdvisor, StreamAdvisor {

    private static final Logger logger = LoggerFactory.getLogger(ObservabilityAdvisor.class);

    @Override
    public String getName() {
        return ObservabilityAdvisor.class.getSimpleName();
    }

    @Override
    public int getOrder() {
        return 0;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        var startTime = System.currentTimeMillis();
        logRequest(request);
        var response = chain.nextCall(request);
        var durationMs = System.currentTimeMillis() - startTime;
        logResponse(response, durationMs);
        return response;
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        // defer: the clock starts on subscription, separately for each subscriber
        return Flux.defer(() -> observeStream(request, chain));
    }

    private Flux<ChatClientResponse> observeStream(ChatClientRequest request, StreamAdvisorChain chain) {
        var startTime = System.currentTimeMillis();
        logRequest(request);
        var lastWithUsage = new AtomicReference<ChatClientResponse>();
        return chain.nextStream(request)
                .doOnNext(chunk -> {
                    var chatResponse = chunk.chatResponse();
                    if (chatResponse != null && chatResponse.getMetadata() != null
                            && chatResponse.getMetadata().getUsage() != null
                            && chatResponse.getMetadata().getUsage().getTotalTokens() > 0) {
                        // Token usage usually arrives only in the last chunk
                        lastWithUsage.set(chunk);
                    }
                })
                .doFinally(signal -> {
                    var durationMs = System.currentTimeMillis() - startTime;
                    logger.info("========== LLM STREAM FINISHED ({}) ==========", signal);
                    var last = lastWithUsage.get();
                    if (last != null) {
                        logMetadata(last);
                    }
                    logger.info("Duration: {} ms", durationMs);
                });
    }

    private void logRequest(ChatClientRequest request) {
        logger.info("========== LLM REQUEST ==========");
        var userMessage = request.prompt().getUserMessage().getText();
        logger.info("User message: {}", userMessage);

        request.prompt().getInstructions().stream()
                .filter(msg -> msg instanceof SystemMessage)
                .findFirst()
                .ifPresent(msg -> logger.info("System message: {}", msg.getText()));
        logger.info("=================================");
    }

    private void logResponse(ChatClientResponse response, long durationMs) {
        logger.info("========== LLM RESPONSE ==========");
        var chatResponse = response.chatResponse();
        if (chatResponse != null && chatResponse.getResult() != null) {
            var content = chatResponse.getResult().getOutput().getText();
            logger.info("Content: {}", content);
            logMetadata(response);
        }
        logger.info("Duration: {} ms", durationMs);
        logger.info("==================================");
    }

    private void logMetadata(ChatClientResponse response) {
        var metadata = response.chatResponse().getMetadata();
        if (metadata == null) {
            return;
        }
        logger.info("Model: {}", metadata.getModel());
        var usage = metadata.getUsage();
        if (usage != null) {
            logger.info("Tokens: prompt={}, completion={}, total={}",
                    usage.getPromptTokens(), usage.getCompletionTokens(), usage.getTotalTokens());
        }
    }

}
