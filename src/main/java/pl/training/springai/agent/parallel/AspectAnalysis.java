package pl.training.springai.agent.parallel;

import java.util.List;

public record AspectAnalysis(double score, List<String> issues, List<String> suggestions) {
}
