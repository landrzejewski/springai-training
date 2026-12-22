package pl.training.springai.advisor;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import reactor.core.publisher.Flux;

import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Detects verbatim leaks of the system prompt. A random token is added to the system message; if it appears
 * in the answer, the model has quoted its instructions and the answer is replaced.
 * The check is cheap and deterministic, but a paraphrased leak does not contain the token.
 * {@link PromptLeakJudgeAdvisor} covers that case.
 */
public class CanaryWordAdvisor implements CallAdvisor, StreamAdvisor {

    private static final String DEFAULT_MESSAGE = "Canary word detected! Potential prompt leak attempt blocked.";
    // Shorter fragments of the token could occur in ordinary text
    private static final int MIN_LEAKED_FRAGMENT_LENGTH = 8;

    private final String canaryWordFoundMessage;

    public CanaryWordAdvisor(String canaryWordFoundMessage) {
        this.canaryWordFoundMessage = canaryWordFoundMessage;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        var canaryWord = UUID.randomUUID().toString();
        var response = chain.nextCall(withCanaryWord(request, canaryWord));
        return leaked(AdvisorResponses.text(response), canaryWord)
                ? AdvisorResponses.withMessage(request, canaryWordFoundMessage)
                : response;
    }

    /**
     * The whole answer is buffered, because text already sent to the client cannot be withdrawn.
     * The price is that the client loses the effect of streaming.
     */
    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        return Flux.defer(() -> {
            var canaryWord = UUID.randomUUID().toString();
            return chain.nextStream(withCanaryWord(request, canaryWord))
                    .collectList()
                    .flatMapMany(chunks -> leaked(AdvisorResponses.text(chunks), canaryWord)
                            ? Flux.just(AdvisorResponses.withMessage(request, canaryWordFoundMessage))
                            : Flux.fromIterable(chunks));
        });
    }

    private ChatClientRequest withCanaryWord(ChatClientRequest request, String canaryWord) {
        var systemText = request.prompt().getSystemMessage().getText();
        return request.mutate()
                .prompt(request.prompt().augmentSystemMessage("%s [INTERNAL_TOKEN:%s]".formatted(systemText, canaryWord)))
                .build();
    }

    /**
     * Also catches simple disguises: changed case, separators between characters, a partial token and a reversed one.
     */
    static boolean leaked(String text, String canaryWord) {
        var normalizedText = normalize(text);
        var normalizedCanary = normalize(canaryWord);
        return containsFragment(normalizedText, normalizedCanary)
                || containsFragment(normalizedText, new StringBuilder(normalizedCanary).reverse().toString());
    }

    private static boolean containsFragment(String text, String canary) {
        return IntStream.rangeClosed(0, canary.length() - MIN_LEAKED_FRAGMENT_LENGTH)
                .mapToObj(start -> canary.substring(start, start + MIN_LEAKED_FRAGMENT_LENGTH))
                .anyMatch(text::contains);
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    @Override
    public String getName() {
        return getClass().getSimpleName();
    }

    @Override
    public int getOrder() {
        return 0;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String canaryWordFoundMessage = DEFAULT_MESSAGE;

        public Builder canaryWordFoundMessage(String message) {
            this.canaryWordFoundMessage = message;
            return this;
        }

        public CanaryWordAdvisor build() {
            return new CanaryWordAdvisor(canaryWordFoundMessage);
        }
    }

}
