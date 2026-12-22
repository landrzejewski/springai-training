package pl.training.springai.agent.parallel;

import java.util.Map;

public record CodeAnalysisReport(Map<Aspect, AspectAnalysis> analyses, double overallScore, long durationMs) {
}
