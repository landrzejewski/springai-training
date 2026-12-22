package pl.training.springai.exercises.evaluation;

import java.util.List;

public record RetrievalEvaluationReport(int topK, double threshold, double hitRate, int answerableQuestions,
                                        List<RetrievalMiss> misses, int noAnswerQuestions,
                                        int noAnswerQuestionsWithEmptyResult, List<RetrievalMiss> noAnswerQuestionsWithResults) {
}
