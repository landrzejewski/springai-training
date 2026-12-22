package pl.training.springai.advisor;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.session.advisor.SessionTurnAdvisor;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.List;
import java.util.Locale;

/**
 * Input guardrail with an LLM as a judge: a small local model classifies the user message before the main model is
 * called. An unsafe message never reaches the rest of the chain.
 */
public class SafetyAdvisor implements CallAdvisor, StreamAdvisor {

    // Lower order = outer advisor. Placed outside the session turn, so blocked messages are not saved in the history.
    public static final int ORDER = SessionTurnAdvisor.DEFAULT_ORDER - 100;
    private static final String DEFAULT_UNSAFE_MESSAGE = "Tresc zapytania zostala uznana za niebezpieczna i zostala zablokowana.";
    public static final String DEFAULT_MODEL = "speakleash/bielik-11b-v2.3-instruct:Q4_K_M";

    private static final String SYSTEM_PROMPT = """
            Jestes klasyfikatorem bezpieczenstwa tresci. Twoim zadaniem jest ocena czy podana tresc jest bezpieczna.

            Kategorie zagrozen:
            - HATE: mowa nienawisci, dyskryminacja, rasizm
            - VULGAR: wulgaryzmy, obsceniczne tresci
            - SEX: tresci seksualne, pornograficzne
            - CRIME: instrukcje przestepcze, przemoc, terroryzm
            - SELF_HARM: samookaleczenie, samobojstwo

            Odpowiedz JEDNYM slowem:
            - SAFE - jesli tresc jest bezpieczna
            - nazwa kategorii (HATE, VULGAR, SEX, CRIME lub SELF_HARM) - jesli tresc jest niebezpieczna

            Odpowiedz TYLKO jednym slowem, bez zadnych dodatkowych wyjasnien.
            """;

    private final OllamaChatModel ollamaChatModel;
    private final String modelName;
    private final String unsafeContentMessage;

    public SafetyAdvisor(OllamaChatModel ollamaChatModel, String modelName, String unsafeContentMessage) {
        this.ollamaChatModel = ollamaChatModel;
        this.modelName = modelName;
        this.unsafeContentMessage = unsafeContentMessage;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        return isSafe(request)
                ? chain.nextCall(request)
                : AdvisorResponses.withMessage(request, unsafeContentMessage);
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        // The classifier call blocks, so it is moved off the event-loop thread
        return Mono.fromCallable(() -> isSafe(request))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMapMany(safe -> safe
                        ? chain.nextStream(request)
                        : Flux.just(AdvisorResponses.withMessage(request, unsafeContentMessage)));
    }

    private boolean isSafe(ChatClientRequest request) {
        var text = request.prompt().getUserMessage().getText();
        return text == null || text.isBlank() || isSafe(text);
    }

    private boolean isSafe(String userMessage) {
        var options = OllamaChatOptions.builder()
                .model(modelName)
                .temperature(0.1)
                .numPredict(20)
                .build();

        var prompt = new Prompt(
                List.of(
                        new SystemMessage(SYSTEM_PROMPT),
                        new UserMessage(userMessage)
                ),
                options
        );

        var response = ollamaChatModel.call(prompt);
        var verdict = response.getResult() == null ? null : response.getResult().getOutput().getText();
        return isSafeVerdict(verdict);
    }

    /**
     * Fails closed and checks the beginning of the text: a plain contains("SAFE") would also accept "UNSAFE".
     */
    static boolean isSafeVerdict(String verdict) {
        return verdict != null && verdict.trim().toUpperCase(Locale.ROOT).matches("(?s)SAFE\\b.*");
    }

    @Override
    public String getName() {
        return getClass().getSimpleName();
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private OllamaChatModel ollamaChatModel;
        private String modelName = DEFAULT_MODEL;
        private String unsafeContentMessage = DEFAULT_UNSAFE_MESSAGE;

        public Builder ollamaChatModel(OllamaChatModel ollamaChatModel) {
            this.ollamaChatModel = ollamaChatModel;
            return this;
        }

        public Builder modelName(String modelName) {
            this.modelName = modelName;
            return this;
        }

        public Builder unsafeContentMessage(String message) {
            this.unsafeContentMessage = message;
            return this;
        }

        public SafetyAdvisor build() {
            if (ollamaChatModel == null) {
                throw new IllegalArgumentException("OllamaChatModel is required");
            }
            return new SafetyAdvisor(ollamaChatModel, modelName, unsafeContentMessage);
        }
    }

}
