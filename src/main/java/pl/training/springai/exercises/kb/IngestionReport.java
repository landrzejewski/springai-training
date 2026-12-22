package pl.training.springai.exercises.kb;

import java.util.Map;

public record IngestionReport(String version, IngestionOptions options, Map<String, FileStats> files,
                              int totalChunks, long durationMs) {
}
