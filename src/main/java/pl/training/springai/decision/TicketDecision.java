package pl.training.springai.decision;

import java.util.Map;

public record TicketDecision(
        String department,
        double departmentConfidence,
        Map<String, Double> departmentProbabilities,
        double urgentProbability,
        double sentimentScore,
        boolean needsHumanReview) {
}
