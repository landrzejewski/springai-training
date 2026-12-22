package pl.training.springai.exercises.support;

import java.util.List;

public record SupportAnswer(String answer, List<String> sources, boolean escalateToHuman) {
}
