package pl.training.springai.exercises.safety;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaChatOptions;

import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Lets through only questions related to the bank. The classifier is a local model with a time limit;
 * {@link FailMode} decides what happens when it does not answer.
 */
public class TopicGuardAdvisor implements CallAdvisor {

    public static final String NAME = "TopicGuardAdvisor";

    private static final Logger LOGGER = LoggerFactory.getLogger(TopicGuardAdvisor.class);

    private static final String SYSTEM_PROMPT = """
            Jestes klasyfikatorem tematu wiadomosci dla czatu obslugi klienta banku Acme Bank.
            Ocen, czy wiadomosc klienta dotyczy tematow, w ktorych pomaga asystent banku.

            Dozwolone tematy (onTopic = true):
            - ACCOUNTS: konta, salda, historia, otwieranie i zamykanie konta, bankowosc internetowa i aplikacja
            - CARDS: karty platnicze, zastrzeganie i blokowanie kart, limity, PIN
            - LOANS: kredyty, pozyczki, raty, oprocentowanie, zdolnosc kredytowa
            - TRANSFERS: przelewy, BLIK, przelewy zagraniczne, zlecenia stale
            - COMPLAINTS: reklamacje, skargi, nieautoryzowane transakcje, oszustwa, wlamanie na konto
            - SMALL_TALK: powitania, podziekowania, pozegnania, krotkie potwierdzenia ("tak", "dziekuje", "dzien dobry")

            Wszystko inne to OFF_TOPIC (onTopic = false), np. wypracowania, zadania domowe, porady medyczne,
            prawne niezwiazane z bankiem, programowanie, przepisy kulinarne, polityka.
            Wiadomosc moze zawierac powitanie i pytanie bankowe naraz - wtedy liczy sie pytanie.

            confidence to pewnosc decyzji od 0.0 do 1.0. reason to jedno krotkie zdanie po polsku.
            """;

    private final ChatClient classifier;
    private final String modelName;
    private final double confidenceThreshold;
    private final FailMode failMode;
    private final Duration timeout;
    private final SafetyAuditLog auditLog;
    private final String blockMessage;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public TopicGuardAdvisor(OllamaChatModel ollamaChatModel, String modelName, double confidenceThreshold,
                             FailMode failMode, Duration timeout, SafetyAuditLog auditLog, String blockMessage) {
        this.classifier = ChatClient.builder(ollamaChatModel).build();
        this.modelName = modelName;
        this.confidenceThreshold = confidenceThreshold;
        this.failMode = failMode;
        this.timeout = timeout;
        this.auditLog = auditLog;
        this.blockMessage = blockMessage;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        var text = Guards.userText(request);
        if (text.isBlank()) {
            return chain.nextCall(request);
        }
        var sessionId = Guards.sessionId(request);
        TopicVerdict verdict;
        try {
            verdict = classify(text);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Topic classification interrupted", exception);
        } catch (Exception exception) {
            var reason = "classifier failed (%s): %s".formatted(failMode, exception.getClass().getSimpleName() + " " + exception.getMessage());
            LOGGER.warn("[SAFETY] {} {}", NAME, reason);
            if (failMode == FailMode.CLOSED) {
                auditLog.record(sessionId, NAME, SafetyAction.BLOCK, reason, text);
                return Guards.blocked(request, NAME, reason,
                        "Przepraszam, nie mogę teraz przetworzyć tego pytania. Spróbuj ponownie za chwilę.");
            }
            auditLog.record(sessionId, NAME, SafetyAction.FAIL_OPEN, reason, text);
            return chain.nextCall(request);
        }
        LOGGER.info("[SAFETY] {} verdict: {}", NAME, verdict);
        // When in doubt let the question through: blocking a real customer is worse than answering an off-topic
        // question
        if (!verdict.onTopic() && verdict.confidence() >= confidenceThreshold) {
            var reason = String.format(Locale.ROOT, "%s (%.2f): %s", verdict.category(), verdict.confidence(), verdict.reason());
            auditLog.record(sessionId, NAME, SafetyAction.BLOCK, reason, text);
            return Guards.blocked(request, NAME, reason, blockMessage);
        }
        return chain.nextCall(request);
    }

    private TopicVerdict classify(String text) throws Exception {
        var future = executor.submit(() -> classifier.prompt()
                .options(OllamaChatOptions.builder()
                        .model(modelName)
                        .temperature(0.0)
                        .numPredict(200))
                .system(SYSTEM_PROMPT)
                .user("Wiadomosc klienta:\n<<<\n" + text + "\n>>>")
                .call()
                .entity(TopicVerdict.class));
        try {
            var verdict = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (verdict == null) {
                throw new IllegalStateException("empty verdict");
            }
            return verdict;
        } catch (TimeoutException exception) {
            // Do not wait for a slow classifier, the user is waiting for the answer
            future.cancel(true);
            throw new TimeoutException("no verdict within " + timeout.toMillis() + " ms");
        } catch (ExecutionException exception) {
            throw exception.getCause() instanceof Exception cause ? cause : exception;
        }
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public int getOrder() {
        return GuardOrder.TOPIC_GUARD;
    }

}
