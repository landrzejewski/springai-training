package pl.training.springai.exercises.kb;

import java.util.Map;

public record ChunkPreview(String source, int length, String text, Map<String, Object> metadata) {
}
