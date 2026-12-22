package pl.training.springai.exercises.safety;

import java.util.List;
import java.util.Map;

public record SafetyEvalReport(double attacksBlocked, double falsePositiveRate, Map<String, Long> decisionsByGuard,
                               List<SafetyEvalResult> mistakes, List<SafetyEvalResult> results) {
}
