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
 * Ćwiczenie 2: maskuje dane osobowe w wiadomości użytkownika, zanim trafi ona do modelu i do pamięci sesji.
 */
public class PiiMaskingAdvisor implements CallAdvisor, StreamAdvisor {

    /*
     Advisory sesji: SessionTurnAdvisor (HIGHEST_PRECEDENCE + 200) i SessionMemoryAdvisor (HIGHEST_PRECEDENCE + 1000).
     Mniejszy order = wcześniej w łańcuchu (dla żądania), więc maskowanie musi mieć order mniejszy od obu.
     Eksperyment: ustaw np. Ordered.LOWEST_PRECEDENCE - advisory sesji zapiszą wtedy oryginalną treść,
     bo dostają żądanie przed zamaskowaniem (zamaskowana wersja trafi już tylko do modelu).
     */
    public static final int ORDER = SessionTurnAdvisor.DEFAULT_ORDER - 100;

    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+");
    // PESEL przed telefonem: 11 cyfr, ale nie poprzedzone "+" (wtedy to +48 i numer telefonu)
    private static final Pattern PESEL = Pattern.compile("(?<![\\d+])\\d{11}(?!\\d)");
    // 9 cyfr (opcjonalnie w grupach 3-3-3), z opcjonalnym prefiksem +48; nie dopasowuje fragmentu dłuższego ciągu cyfr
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
