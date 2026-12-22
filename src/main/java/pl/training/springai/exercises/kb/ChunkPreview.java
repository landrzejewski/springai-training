package pl.training.springai.exercises.kb;

import java.util.Map;

/**
 * Ćwiczenie 4: podgląd fragmentu przed zapisem do bazy wektorowej.
 */
public record ChunkPreview(String source, int length, String text, Map<String, Object> metadata) {
}
