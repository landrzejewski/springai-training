package pl.training.springai.exercises.evaluation;

import java.util.List;

public record AnswerEvaluation(String question, String expectedAnswer, String answer, List<String> contextSources,
                               boolean relevant, boolean grounded, boolean refused, boolean passed) {
}
