package pl.training.springai.exercises.evaluation;

import java.util.List;

public record AnswerEvaluationReport(int topK, double threshold, double relevancy, double factChecking,
                                     double refusalRate, List<AnswerEvaluation> failed, long durationMs) {
}
