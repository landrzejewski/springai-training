package pl.training.springai.agent.evaluator;

import java.util.Arrays;
import java.util.List;

public record Evaluation(List<CriterionScore> scores, String feedback) {

    double weightedScore() {
        return Arrays.stream(Criterion.values())
                .mapToDouble(criterion -> criterion.weight() * scoreOf(criterion))
                .sum();
    }

    boolean meetsMinimumScores() {
        return Arrays.stream(Criterion.values())
                .allMatch(criterion -> scoreOf(criterion) >= criterion.minimumScore());
    }

    /**
     * A criterion skipped by the model counts as 0, so an incomplete evaluation cannot be accepted.
     */
    private double scoreOf(Criterion criterion) {
        return scores.stream()
                .filter(score -> score.criterion() == criterion)
                .mapToDouble(CriterionScore::score)
                .findFirst()
                .orElse(0);
    }

}
