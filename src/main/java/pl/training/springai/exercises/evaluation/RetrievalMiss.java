package pl.training.springai.exercises.evaluation;

import java.util.List;

public record RetrievalMiss(String question, String expectedSource, List<String> returnedSources) {
}
