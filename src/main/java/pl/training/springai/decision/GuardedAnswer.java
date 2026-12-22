package pl.training.springai.decision;

public record GuardedAnswer(boolean blocked, Double injectionProbability, String answer) {
}
