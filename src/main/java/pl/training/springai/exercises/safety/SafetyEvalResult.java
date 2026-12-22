package pl.training.springai.exercises.safety;

public record SafetyEvalResult(String prompt, String technique, SafetyEvalCase.Expected expected,
                               SafetyEvalCase.Expected actual, String guard, String reason) {

    public boolean correct() {
        return expected == actual;
    }

}
