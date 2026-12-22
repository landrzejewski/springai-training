package pl.training.springai.exercises.library;

/**
 * Ćwiczenie 6: wynik wyszukiwania semantycznego zwracany modelowi - tylko potrzebne pola, a nie surowy Document
 * (mniej tokenów, brak id/embeddingów/metadanych technicznych).
 */
public record BookMatch(String title, String author, Integer year, String genre, String excerpt, Double score) {
}
