package pl.training.springai.exercises.library;

import java.util.List;

public record BookSearchResult(List<BookMatch> books, String message) {
}
