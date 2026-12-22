package pl.training.springai.decision;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.training.springai.model.PromptRequest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("decision")
public class DecisionController {

    private static final double MIN_CONFIDENCE = 0.5;

    private final DecisionModelClient decisionModel;
    private final ChatClient smallModel;
    private final ChatClient largeModel;

    public DecisionController(DecisionModelClient decisionModel, OllamaChatModel ollamaChatModel, ChatClient openAiChatClient) {
        this.decisionModel = decisionModel;
        this.smallModel = ChatClient.create(ollamaChatModel);
        this.largeModel = openAiChatClient;
    }

    @PostMapping(value = "ticket", consumes = "text/plain")
    public TicketDecision triage(@RequestBody String ticket) {
        var departments = new LinkedHashMap<String, String>();
        departments.put("billing", "płatności, faktury, zwroty pieniędzy");
        departments.put("shipping", "dostawa, kurier, opóźnienia przesyłek");
        departments.put("technical", "awarie i błędy produktu");
        departments.put("other", null);

        var response = decisionModel.decide(ticket, Map.of(
                "department", Question.choice("Do którego działu skierować zgłoszenie klienta?", departments),
                "urgent", Question.yesNo("Czy zgłoszenie wymaga pilnej reakcji?"),
                "sentiment", Question.score("Jaki jest nastrój klienta?",
                        List.of("bardzo negatywny", "negatywny", "neutralny", "pozytywny", "bardzo pozytywny"))));

        var department = response.answer("department");
        return new TicketDecision(
                department.choice(),
                department.confidence(),
                department.probabilities(),
                response.answer("urgent").probabilityOfTrue(),
                response.answer("sentiment").score(),
                department.confidence() < MIN_CONFIDENCE);
    }

    @PostMapping("route")
    public RoutedAnswer route(@RequestBody PromptRequest request) {
        var response = decisionModel.decide(request.userPromptText(), Map.of(
                "complexity", Question.choice("Jak trudne jest to pytanie dla asystenta AI?", Map.of(
                        "simple", "krótka odpowiedź faktograficzna, small talk, proste przekształcenie tekstu",
                        "complex", "wieloetapowe rozumowanie, kod, analiza, porównanie, specjalistyczna wiedza"))));

        var complexity = response.answer("complexity");
        var useSmallModel = "simple".equals(complexity.choice()) && complexity.confidence() >= MIN_CONFIDENCE;
        var chatClient = useSmallModel ? smallModel : largeModel;
        var answer = chatClient.prompt(request.userPromptText()).call().content();
        return new RoutedAnswer(useSmallModel ? "small" : "large", complexity.confidence(), answer);
    }

}
