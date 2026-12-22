package pl.training.springai.exercises.evaluation;

public record EvalCase(String question, String expectedSource, String expectedAnswer) {

    public boolean answerable() {
        return expectedSource != null;
    }

}
