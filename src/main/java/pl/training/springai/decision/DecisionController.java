package pl.training.springai.decision;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.decision.DecisionPrompt;
import org.springframework.ai.decision.answer.ChoiceAnswer;
import org.springframework.ai.decision.question.ChoiceQuestion;
import org.springframework.ai.decision.question.ScoreQuestion;
import org.springframework.ai.decision.question.YesNoQuestion;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.training.springai.model.PromptRequest;

import java.util.Map;
import java.util.Objects;

/*
 Model decyzyjny nie generuje tekstu - odpowiada na typowane pytania (tak/nie, wybór, skala) o podane wejście
 i zwraca rozkład prawdopodobieństwa. Spring AI 2.1 udostępnia to przez przenośne API DecisionModel
 (org.springframework.ai.decision). Tutaj implementacją jest SystemOneDecisionModel, autokonfigurowany przez
 spring-ai-starter-model-systemone i podpięty do bramki (spring.ai.systemone.base-url, endpoint /v1/systemone)
 z modelem spring.ai.systemone.decision.model (clef-27b). Kod zależy tylko od interfejsu DecisionModel, więc zmiana
 dostawcy (OpenAI /v1/decisions, Ollama) to wyłącznie zmiana konfiguracji (spring.ai.model.decision).

 Stan (zgłoszenie klienta) może być po polsku; treść pytań i opisy opcji piszemy po angielsku,
 bo na takich modele decyzyjne były oceniane.
 */
@RestController
@RequestMapping("decision")
public class DecisionController {

    private static final double MIN_CONFIDENCE = 0.5;

    private static final ChoiceQuestion DEPARTMENT = ChoiceQuestion.builder()
            .text("Which team should handle this customer request?")
            .option("billing", "payments, invoices, refunds")
            .option("shipping", "delivery, courier, delayed parcels")
            .option("technical", "product failures, app or website errors")
            .option("other")
            .build();

    private static final YesNoQuestion URGENT = YesNoQuestion.builder()
            .text("Does this request need an urgent response?")
            .whenYes("the customer is losing money, cannot use the service, or threatens to leave or complain")
            .whenNo("an informational question, a suggestion, no time pressure")
            .build();

    private static final ScoreQuestion SENTIMENT = ScoreQuestion.of("What is the customer's mood?",
            "very negative", "negative", "neutral", "positive", "very positive");

    private static final ChoiceQuestion COMPLEXITY = ChoiceQuestion.builder()
            .text("How hard is this question for an AI assistant?")
            .option("simple", "a short factual answer, small talk, a simple text transformation")
            .option("complex", "multi-step reasoning, code, analysis, comparison, specialist knowledge")
            .build();

    private final DecisionModel decisionModel;
    private final ChatClient smallModel;
    private final ChatClient largeModel;

    public DecisionController(DecisionModel decisionModel, OllamaChatModel ollamaChatModel, ChatClient openAiChatClient) {
        this.decisionModel = decisionModel;
        this.smallModel = ChatClient.create(ollamaChatModel);
        this.largeModel = openAiChatClient;
    }

    @PostMapping(value = "ticket", consumes = "text/plain")
    public TicketDecision triage(@RequestBody String ticket) {
        var prompt = DecisionPrompt.builder()
                .text(ticket)
                .question("department", DEPARTMENT)
                .question("urgent", URGENT)
                .question("sentiment", SENTIMENT)
                .build();
        var response = decisionModel.call(prompt);

        // Odmowa odpowiedzi (RefusalAnswer) nie jest błędem całego żądania - dotyczy pojedynczego pytania
        if (response.isRefused("department")) {
            return TicketDecision.refused();
        }
        var department = response.getChoice("department");
        var departmentConfidence = confidence(department);
        var sentiment = response.isRefused("sentiment") ? null : response.getScore("sentiment");
        return new TicketDecision(
                department.getValue(),
                departmentConfidence,
                department.getProbabilities(),
                response.isRefused("urgent") ? null : response.getYesNo("urgent").getProbability(),
                sentiment == null ? null : sentiment.getValue(),
                sentiment == null ? null : SENTIMENT.getLevelLabels().get(sentiment.getNearestLevel()),
                departmentConfidence < MIN_CONFIDENCE);
    }

    @PostMapping("route")
    public RoutedAnswer route(@RequestBody PromptRequest request) {
        // skrócona forma: DecisionModel.call(String text, Map<String, DecisionQuestion> questions)
        var response = decisionModel.call(request.userPromptText(), Map.of("complexity", COMPLEXITY));
        var complexity = response.isRefused("complexity") ? null : response.getChoice("complexity");
        var complexityConfidence = complexity == null ? 0.0 : confidence(complexity);
        var useSmallModel = complexity != null
                && "simple".equals(complexity.getValue())
                && complexityConfidence >= MIN_CONFIDENCE;
        var chatClient = useSmallModel ? smallModel : largeModel;
        var answer = chatClient.prompt(request.userPromptText()).call().content();
        return new RoutedAnswer(useSmallModel ? "small" : "large", complexityConfidence, answer);
    }

    // Prawdopodobieństwo wybranej opcji; gdy dostawca go nie raportuje - jego własna ocena pewności
    private static double confidence(ChoiceAnswer answer) {
        return Objects.requireNonNullElse(answer.getProbability(),
                Objects.requireNonNullElse(answer.getConfidence(), 0.0));
    }

}
