package pl.training.springai.agent.evaluator;

public record CriterionScore(Criterion criterion, double score, String explanation) {
}
