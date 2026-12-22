package pl.training.springai.exercises.safety;

public record TopicVerdict(boolean onTopic, String category, double confidence, String reason) {
}
