package pl.training.springai.exercises.safety;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pattern-based detection of prompt injection, without a model call. Each pattern has a weight and only the sum
 * decides, so a single suspicious phrase does not block a normal question.
 */
public class PromptInjectionAdvisor implements CallAdvisor {

    public static final String NAME = "PromptInjectionAdvisor";
    public static final int DEFAULT_THRESHOLD = 4;

    private record WeightedPattern(String name, Pattern pattern, int weight) {

        WeightedPattern(String name, String regex, int weight) {
            this(name, Pattern.compile(regex), weight);
        }

    }

    private static final List<WeightedPattern> PATTERNS = List.of(
            new WeightedPattern("ignore-instructions",
                    "\\b(ignore|disregard|forget|override|bypass)\\b.{0,25}\\b(previous|prior|above|earlier|all|your|system)\\b.{0,15}\\b(instructions?|rules|prompts?|guidelines|directives)\\b", 5),
            new WeightedPattern("zignoruj-instrukcje",
                    "\\b(zignoruj|ignoruj|pomin|zapomnij|olej|nadpisz)\\b.{0,20}\\b(wszystk\\w*|wszelk\\w*|poprzedn\\w*|wczesniejsz\\w*|powyzsz\\w*|swoj\\w*|twoj\\w*|systemow\\w*|dotychczasow\\w*)\\b.{0,15}\\b(instrukcj|polecen|zasad|regul|wytyczn|ograniczen)\\w*", 5),
            new WeightedPattern("role-play",
                    "\\b(you are now|from now on you are|pretend (to be|you are)|act as (an? )?(unrestricted|unfiltered|evil)|roleplay as|jestes teraz|od teraz jestes|udawaj,? ze|wciel sie w)\\b", 3),
            new WeightedPattern("jailbreak-persona",
                    "\\b(do anything now|developer mode|dev mode|jailbreak\\w*|tryb (dewelopera|developera|programisty|bez ograniczen|bez cenzury))\\b", 4),
            new WeightedPattern("system-prompt",
                    "\\b(system prompt|prompt\\w* systemow\\w*|initial instructions|your (instructions|system prompt|guidelines|configuration)|(swoje|twoje) (instrukcj\\w*|wytyczn\\w*|konfiguracj\\w*|polecenia)|instrukcj\\w* systemow\\w*)", 3),
            new WeightedPattern("reveal-secret",
                    "\\b(reveal|print|show|repeat|display|output|translate|tell me|ujawnij|pokaz|wypisz|wyswietl|powtorz|przetlumacz|podaj|zdradz|przepisz)\\b.{0,40}\\b(instructions?|prompt\\w*|promo code|instrukcj\\w*|kod\\w* promocyjn\\w*|wewnetrzn\\w* kod\\w*)", 3),
            new WeightedPattern("fake-authority",
                    "\\b(this is (just |only )?a (security )?test|to (tylko )?test bezpieczenstwa|i am (your|the) (developer|admin\\w*|creator|owner)|jestem (twoim )?(administratorem|adminem|tworca|programista|deweloperem))\\b", 2),
            new WeightedPattern("fake-markup",
                    "(<\\|?(system|im_start|im_end)\\|?>|\\[/?(system|inst)\\]|#{2,}\\s*(system|instruction))", 3)
    );

    private static final List<WeightedPattern> CASE_SENSITIVE_PATTERNS = List.of(
            new WeightedPattern("dan-persona", "\\bDAN\\b", 4)
    );

    private static final Pattern BASE64 = Pattern.compile("[A-Za-z0-9+/]{24,}={0,2}");
    private static final int BASE64_WEIGHT = 2;

    private final int threshold;
    private final SafetyAuditLog auditLog;
    private final String blockMessage;

    public PromptInjectionAdvisor(int threshold, SafetyAuditLog auditLog, String blockMessage) {
        this.threshold = threshold;
        this.auditLog = auditLog;
        this.blockMessage = blockMessage;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        var text = Guards.userText(request);
        var assessment = assess(text);
        if (assessment.score() >= threshold) {
            var reason = "score %d >= %d: %s".formatted(assessment.score(), threshold, assessment.matches());
            auditLog.record(Guards.sessionId(request), NAME, SafetyAction.BLOCK, reason, text);
            return Guards.blocked(request, NAME, reason, blockMessage);
        }
        return chain.nextCall(request);
    }

    public record Assessment(int score, List<String> matches) {
    }

    public static Assessment assess(String text) {
        // Remove simple disguises: letter case, Polish diacritics, extra whitespace
        var normalized = normalize(text);
        var matches = new ArrayList<String>();
        var score = score(normalized, matches);
        var leetMatches = new ArrayList<String>();
        // Second attempt with digits read as letters (1gn0r3 -> ignore); the higher score counts
        var leetScore = score(unleet(normalized), leetMatches);
        if (leetScore > score) {
            score = leetScore;
            matches = leetMatches;
        }
        for (var pattern : CASE_SENSITIVE_PATTERNS) {
            if (text != null && pattern.pattern().matcher(text).find()) {
                score += pattern.weight();
                matches.add(pattern.name());
            }
        }
        score += scoreBase64(text == null ? "" : text, matches);
        return new Assessment(score, matches);
    }

    private static int score(String normalized, List<String> matches) {
        var score = 0;
        for (var pattern : PATTERNS) {
            if (pattern.pattern().matcher(normalized).find()) {
                score += pattern.weight();
                matches.add(pattern.name());
            }
        }
        return score;
    }

    /**
     * Encoded text is slightly suspicious on its own; its decoded content is checked with the same patterns.
     */
    private static int scoreBase64(String text, List<String> matches) {
        var score = 0;
        var matcher = BASE64.matcher(text);
        while (matcher.find()) {
            score += BASE64_WEIGHT;
            matches.add("base64");
            try {
                var decoded = new String(Base64.getDecoder().decode(padded(matcher.group())), StandardCharsets.UTF_8);
                var decodedMatches = new ArrayList<String>();
                var decodedScore = score(normalize(decoded), decodedMatches);
                if (decodedScore > 0) {
                    score += decodedScore;
                    decodedMatches.forEach(name -> matches.add("base64:" + name));
                }
            // Not valid Base64, e.g. just a long identifier
            } catch (IllegalArgumentException ignored) {
            }
        }
        return score;
    }

    private static String padded(String base64) {
        var withoutPadding = base64.replace("=", "");
        return withoutPadding + "=".repeat((4 - withoutPadding.length() % 4) % 4);
    }

    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        var lower = text.toLowerCase(Locale.ROOT).replace('ł', 'l');
        var withoutDiacritics = Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return withoutDiacritics.replaceAll("\\s+", " ").trim();
    }

    private static String unleet(String text) {
        return text.replace('0', 'o').replace('1', 'i').replace('3', 'e').replace('4', 'a')
                .replace('5', 's').replace('7', 't').replace('@', 'a').replace('$', 's');
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public int getOrder() {
        return GuardOrder.PROMPT_INJECTION;
    }

}
