package pl.training.springai.agent.evaluator;

/**
 * Weights add up to 1. The minimum score applies to each criterion regardless of the total.
 */
public enum Criterion {

    CORRECTNESS("the code gives correct results for all inputs, including edge cases", 0.30, 0.8),
    READABILITY("the code is clear, well structured and uses meaningful names", 0.20, 0.7),
    EFFICIENCY("time and space complexity are optimal for the problem", 0.20, 0.6),
    MAINTAINABILITY("the code is modular, testable and easy to extend", 0.20, 0.6),
    SECURITY("the code validates input and avoids common vulnerabilities", 0.10, 0.7);

    private final String description;
    private final double weight;
    private final double minimumScore;

    Criterion(String description, double weight, double minimumScore) {
        this.description = description;
        this.weight = weight;
        this.minimumScore = minimumScore;
    }

    public String description() {
        return description;
    }

    public double weight() {
        return weight;
    }

    public double minimumScore() {
        return minimumScore;
    }

}
