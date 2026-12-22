package pl.training.springai.exercises.advisor;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.session.advisor.SessionTurnAdvisor;
import reactor.core.publisher.Flux;

import java.util.regex.Pattern;

/**
 * Masks personal data in the user message before it leaves the application. Only the user message is processed;
 * tool results and documents added by RAG are not.
 */
public class PiiMaskingAdvisor implements CallAdvisor, StreamAdvisor {

    // Outside the session turn, so the history in the database contains masked text as well
    public static final int ORDER = SessionTurnAdvisor.DEFAULT_ORDER - 100;

    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+");
    private static final Pattern PESEL = Pattern.compile("(?<![\\d+])\\d{11}(?!\\d)");
    private static final Pattern PHONE = Pattern.compile("(?<![\\w+])(\\+48[ -]?)?\\d{3}[ -]?\\d{3}[ -]?\\d{3}(?!\\d)");

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest chatClientRequest, CallAdvisorChain callAdvisorChain) {
        return callAdvisorChain.nextCall(mask(chatClientRequest));
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest chatClientRequest, StreamAdvisorChain streamAdvisorChain) {
        return streamAdvisorChain.nextStream(mask(chatClientRequest));
    }

    private ChatClientRequest mask(ChatClientRequest request) {
        var maskedPrompt = request.prompt()
                .augmentUserMessage(userMessage -> userMessage.mutate()
                        .text(mask(userMessage.getText()))
                        .build());
        return request.mutate()
                .prompt(maskedPrompt)
                .build();
    }

    static String mask(String text) {
        if (text == null) {
            return null;
        }
        var result = EMAIL.matcher(text).replaceAll("[EMAIL]");
        result = PESEL.matcher(result).replaceAll("[PESEL]");
        result = PHONE.matcher(result).replaceAll("[PHONE]");
        return result;
    }

    @Override
    public String getName() {
        return PiiMaskingAdvisor.class.getSimpleName();
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

}
