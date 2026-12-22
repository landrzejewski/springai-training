package pl.training.mcpserver.library;

import java.util.List;

public record BookSearchResult(List<Book> books, String message) {
}
