package pl.training.springai.decision;

import java.util.Map;

public record DecisionRequest(String model, Object state, Map<String, Question> questions) {
}
