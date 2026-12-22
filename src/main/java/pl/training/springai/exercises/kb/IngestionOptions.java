package pl.training.springai.exercises.kb;

public record IngestionOptions(int chunkSize, boolean faqSplitter, boolean keywords) {
}
