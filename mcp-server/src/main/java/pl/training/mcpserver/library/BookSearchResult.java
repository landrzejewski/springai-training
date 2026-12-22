package pl.training.mcpserver.library;

import java.util.List;

/**
 * Ćwiczenie 9: wynik searchBooks z komunikatem dla modelu - pusta lista bez komentarza bywa traktowana jak błąd
 * narzędzia i "łatana" wiedzą własną modelu (zobacz Ćwiczenie 6).
 */
public record BookSearchResult(List<Book> books, String message) {
}
