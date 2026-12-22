package pl.training.springai.exercises.kb;

import java.util.Map;

/**
 * Ćwiczenie 4: wynik uruchomienia pipeline'u indeksowania.
 */
public record IngestionReport(String version, IngestionOptions options, Map<String, FileStats> files,
                              int totalChunks, long durationMs) {
}
