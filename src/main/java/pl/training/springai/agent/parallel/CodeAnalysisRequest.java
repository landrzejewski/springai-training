package pl.training.springai.agent.parallel;

public record CodeAnalysisRequest(String sourceCode, String language, String context) {
}
