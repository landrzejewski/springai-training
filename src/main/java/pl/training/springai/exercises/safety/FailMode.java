package pl.training.springai.exercises.safety;

/**
 * What a guard does when it cannot make a decision: OPEN lets the request through (availability first),
 * CLOSED blocks it (safety first).
 */
public enum FailMode {
    OPEN, CLOSED
}
