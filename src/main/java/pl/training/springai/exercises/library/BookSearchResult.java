package pl.training.springai.exercises.library;

import java.util.List;

/**
 * Ćwiczenie 6 (dla chętnych): wynik narzędzia z komunikatem dla modelu.
 * <p>
 * Pusta lista bez komentarza bywa interpretowana przez model jako błąd narzędzia i ponawiana albo "łatana" wiedzą
 * własną. Jawny komunikat "nic nie znaleziono" sprawia, że model uczciwie mówi, że biblioteka nie ma takich książek.
 * Wariant "najlepszy wynik z ostrzeżeniem" zwiększa ryzyko polecenia książki niezwiązanej z tematem.
 */
public record BookSearchResult(List<BookMatch> books, String message) {
}
