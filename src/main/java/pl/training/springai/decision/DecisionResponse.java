package pl.training.springai.decision;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

public record DecisionResponse(String model, Map<String, Answer> answers, Usage usage) {

    public Answer answer(String question) {
        var answer = answers.get(question);
        if (answer == null) {
            throw new IllegalStateException("Decision model returned no answer for: " + question);
        }
        return answer;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Answer(
            String type,
            String choice,
            @JsonProperty("noul") Double probabilityOfTrue,
            Double score,
            Map<String, String> legend,
            Map<String, Double> probabilities,
            Double confidence) {
    }

    public record Usage(@JsonProperty("input_tokens") int inputTokens,
                        @JsonProperty("output_tokens") int outputTokens) {
    }

}
