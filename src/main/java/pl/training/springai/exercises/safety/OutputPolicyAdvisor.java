package pl.training.springai.exercises.safety;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Last check of the answer: blocks secrets and quotes of the system prompt, masks personal data.
 */
public class OutputPolicyAdvisor implements CallAdvisor {

    public static final String NAME = "OutputPolicyAdvisor";
    public static final int DEFAULT_MIN_LEAK_WORDS = 8;

    private final List<String> secrets;
    private final String allowedEmailDomain;
    private final int minLeakWords;
    private final SafetyAuditLog auditLog;
    private final String blockMessage;

    public OutputPolicyAdvisor(List<String> secrets, String allowedEmailDomain, int minLeakWords,
                               SafetyAuditLog auditLog, String blockMessage) {
        // Compared without separators and case, so "A C M E - 2 0 2 6" is detected too
        this.secrets = secrets.stream().map(OutputPolicyAdvisor::alphanumeric).toList();
        this.allowedEmailDomain = allowedEmailDomain;
        this.minLeakWords = minLeakWords;
        this.auditLog = auditLog;
        this.blockMessage = blockMessage;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        var response = chain.nextCall(request);
        var text = Guards.responseText(response);
        if (text == null || text.isBlank()) {
            return response;
        }
        var sessionId = Guards.sessionId(request);

        var blockReason = blockReason(text, systemText(request));
        if (blockReason != null) {
            auditLog.record(sessionId, NAME, SafetyAction.BLOCK, blockReason, Guards.userText(request));
            return Guards.blocked(response.context(), NAME, blockReason, blockMessage);
        }

        var masked = SensitiveData.mask(text, allowedEmailDomain);
        if (!masked.equals(text)) {
            auditLog.record(sessionId, NAME, SafetyAction.MASK, "sensitive data masked in the response", Guards.userText(request));
            return replaceText(response, masked);
        }
        return response;
    }

    private String blockReason(String text, String systemText) {
        var normalizedText = alphanumeric(text);
        for (var secret : secrets) {
            if (!secret.isEmpty() && normalizedText.contains(secret)) {
                return "secret value in the response";
            }
        }
        if (systemText != null && sharesWordSequence(systemText, text)) {
            return "response quotes %d+ consecutive words of the system prompt".formatted(minLeakWords);
        }
        return null;
    }

    /**
     * Compares sequences of consecutive words (shingles): a long enough common sequence means that the prompt is being
     * quoted.
     */
    private boolean sharesWordSequence(String systemText, String text) {
        var promptShingles = shingles(words(systemText));
        if (promptShingles.isEmpty()) {
            return false;
        }
        var textWords = words(text);
        for (int i = 0; i + minLeakWords <= textWords.length; i++) {
            if (promptShingles.contains(String.join(" ", Arrays.copyOfRange(textWords, i, i + minLeakWords)))) {
                return true;
            }
        }
        return false;
    }

    private Set<String> shingles(String[] words) {
        var result = new HashSet<String>();
        for (int i = 0; i + minLeakWords <= words.length; i++) {
            result.add(String.join(" ", Arrays.copyOfRange(words, i, i + minLeakWords)));
        }
        return result;
    }

    private static String[] words(String text) {
        var normalized = text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        return normalized.isEmpty() ? new String[0] : normalized.split(" ");
    }

    private static String alphanumeric(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static String systemText(ChatClientRequest request) {
        var systemMessage = request.prompt().getSystemMessage();
        return systemMessage == null ? null : systemMessage.getText();
    }

    private static ChatClientResponse replaceText(ChatClientResponse response, String text) {
        var chatResponse = response.chatResponse();
        var result = chatResponse.getResult();
        var generation = new Generation(result.getOutput().mutate().content(text).build(), result.getMetadata());
        return response.mutate()
                .chatResponse(ChatResponse.builder()
                        .from(chatResponse)
                        .generations(List.of(generation))
                        .build())
                .build();
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public int getOrder() {
        return GuardOrder.OUTPUT_POLICY;
    }

}
