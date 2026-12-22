package pl.training.springai.agent.evaluator;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class EvaluationTest {

    @Test
    void criterionWeightsSumToOne() {
        assertThat(Arrays.stream(Criterion.values()).mapToDouble(Criterion::weight).sum()).isCloseTo(1.0, within(1e-9));
    }

    @Test
    void weighsScores() {
        var evaluation = evaluation(0.9);

        assertThat(evaluation.weightedScore()).isCloseTo(0.9, within(1e-9));
        assertThat(evaluation.meetsMinimumScores()).isTrue();
    }

    @Test
    void missingCriterionCountsAsZero() {
        var evaluation = new Evaluation(List.of(new CriterionScore(Criterion.CORRECTNESS, 1.0, "")), "");

        assertThat(evaluation.weightedScore()).isCloseTo(Criterion.CORRECTNESS.weight(), within(1e-9));
        assertThat(evaluation.meetsMinimumScores()).isFalse();
    }

    private static Evaluation evaluation(double score) {
        return new Evaluation(Arrays.stream(Criterion.values())
                .map(criterion -> new CriterionScore(criterion, score, ""))
                .toList(), "");
    }

}
