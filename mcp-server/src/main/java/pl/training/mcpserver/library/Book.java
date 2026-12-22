package pl.training.mcpserver.library;

/**
 * Ćwiczenie 9: książka w katalogu serwera MCP. Serwer ma własny model i własną kopię katalogu
 * (books-catalog.json z liczbą egzemplarzy) - nie zależy od modułu głównej aplikacji.
 */
public record Book(String title, String author, String genre, int year, String description, int copies) {

    public Book withCopies(int copies) {
        return new Book(title, author, genre, year, description, copies);
    }

}
