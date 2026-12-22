package pl.training.springai.agent.evaluator;

import java.util.List;

public record OptimizedCode(String code, double score, boolean accepted, List<Iteration> iterations) {

    public record Iteration(int number, String code, double score, boolean accepted, Evaluation evaluation) {
    }

}
