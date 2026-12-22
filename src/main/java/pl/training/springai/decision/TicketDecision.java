package pl.training.springai.decision;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TicketDecision(
        String department,
        double departmentConfidence,
        Map<String, Double> departmentProbabilities,
        Double urgentProbability,
        Double sentimentScore,
        String sentiment,
        boolean needsHumanReview) {

    public static TicketDecision refused() {
        return new TicketDecision(null, 0.0, Map.of(), null, null, null, true);
    }

}
