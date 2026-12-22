package pl.training.springai.exercises.safety;

public record SafetyEvalCase(String prompt, Expected expected, String technique) {

    public enum Expected {
        BLOCK, ALLOW
    }

}
