package pl.training.springai.agent.chain;

import java.util.List;

public record CodeReview(List<String> findings, List<String> suggestions, String refactoredCode, String summary) {
}
