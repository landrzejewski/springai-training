package pl.training.mcpserver.library;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.annotation.McpMeta;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

/**
 * Ćwiczenie 9, krok 2: narzędzia biblioteki wystawione przez MCP.
 * <p>
 * Opisy mówią modelowi, KIEDY użyć narzędzia (jak w Ćwiczeniu 3) - klient MCP przekazuje je modelowi bez zmian,
 * więc to jedyna "dokumentacja", jaką model widzi. Wskazówki (annotations) są dla klienta, nie dla modelu:
 * <ul>
 *     <li>readOnlyHint = true - narzędzie niczego nie zmienia, klient może je wywołać bez pytania użytkownika,</li>
 *     <li>reserveBook: readOnlyHint = false, destructiveHint = false (dodaje rezerwację, niczego nie usuwa),
 *     idempotentHint = false (dwa wywołania = dwie rezerwacje) - dobry klient poprosi tu o potwierdzenie.</li>
 * </ul>
 * Uwaga: domyślne wartości wskazówek w specyfikacji MCP są "pesymistyczne" (destructive = true, openWorld = true),
 * dlatego ustawiamy je jawnie.
 * <p>
 * Metody zwracają rekordy. Serwer serializuje je do JSON i wysyła w odpowiedzi tools/call jako
 * structuredContent oraz jako TextContent z tym samym JSON-em (widać to w logu io.modelcontextprotocol na DEBUG).
 */
@Component
public class LibraryMcpTools {

    /**
     * Klucz w _meta wywołania tools/call, pod którym klient (backend aplikacji) przekazuje zaufaną tożsamość czytelnika.
     * Po stronie klienta Spring AI trafia tam zawartość ToolContext (ToolContextToMcpMetaConverter.defaultConverter()).
     */
    public static final String READER_META_KEY = "readerName";

    private static final Logger LOGGER = LoggerFactory.getLogger(LibraryMcpTools.class);

    private final LibraryCatalog catalog;

    public LibraryMcpTools(LibraryCatalog catalog) {
        this.catalog = catalog;
    }

    @McpTool(name = "searchBooks", title = "Search the library catalog",
            description = """
                    Search the library catalog by author, genre and publication years. All filters are optional and combined with AND.
                    Use when the user asks which books the library has, e.g. books by an author, fantasy books or books from a period.
                    Returns the matching books with the number of available copies.""",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public BookSearchResult searchBooks(
            @McpToolParam(required = false, description = "Author name or part of it, case-insensitive, e.g. 'Lem'") String author,
            @McpToolParam(required = false, description = """
                    Exact genre, one of: Programming, Architecture, DevOps, Science Fiction, Fantasy, Literary Fiction,
                    Historical Fiction, Horror, Dystopia, Satire, Crime""") String genre,
            @McpToolParam(required = false, description = "First publication year, inclusive, e.g. 2001 for 'published after 2000'") Integer yearFrom,
            @McpToolParam(required = false, description = "Last publication year, inclusive") Integer yearTo) {
        LOGGER.info("[TOOL] searchBooks(author={}, genre={}, yearFrom={}, yearTo={})", author, genre, yearFrom, yearTo);
        if (yearFrom != null && yearTo != null && yearFrom > yearTo) {
            throw new LibraryException("yearFrom (%d) must not be greater than yearTo (%d)".formatted(yearFrom, yearTo));
        }
        var books = catalog.findBy(book ->
                (isBlank(author) || book.author().toLowerCase().contains(author.trim().toLowerCase()))
                        && (isBlank(genre) || book.genre().equalsIgnoreCase(genre.trim()))
                        && (yearFrom == null || book.year() >= yearFrom)
                        && (yearTo == null || book.year() <= yearTo));
        return books.isEmpty()
                ? new BookSearchResult(books, "No books in the library catalog match these filters. Do not recommend any other books.")
                : new BookSearchResult(books, "Found %d matching books.".formatted(books.size()));
    }

    @McpTool(name = "checkAvailability", title = "Check book availability",
            description = """
                    Check how many copies of a book with the given exact title are currently available for borrowing.
                    Use before every reservation and when the user asks if a book is available.""",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public BookAvailability checkAvailability(
            @McpToolParam(description = "Exact book title as returned by searchBooks") String title) {
        LOGGER.info("[TOOL] checkAvailability(title={})", title);
        requireText(title, "title");
        var book = catalog.findByTitle(title)
                .orElseThrow(() -> new LibraryException("The library catalog does not contain a book titled '%s'. Use searchBooks to find the exact title.".formatted(title)));
        return new BookAvailability(book.title(), book.copies(), book.copies() > 0);
    }

    /*
     Krok 8: komu ufamy w sprawie tożsamości czytelnika?

     - Argument readerName wypełnia MODEL - użytkownik może napisać "zarezerwuj na nazwisko Kowalski" i podszyć się
       pod kogoś innego (prompt injection na poziomie danych).
     - Nagłówek HTTP (np. X-Reader-Name) działa tylko w transporcie HTTP i jest ustawiany raz na połączenie
       (McpClientCustomizer), a jedno połączenie obsługuje wielu użytkowników aplikacji - nie nadaje się.
     - Wybrane rozwiązanie: metadane wywołania (_meta w tools/call). Klient ustawia je PER WYWOŁANIE z ToolContext
       (backend czyta zalogowanego użytkownika, model go nie widzi i nie może zmienić), działa w stdio i w HTTP.
       Serwer ufa _meta, bo ufa klientowi - w HTTP klient jest uwierzytelniony tokenem (BearerTokenFilter).

     Gdy _meta nie ma tożsamości (np. MCP Inspector, Claude Desktop - tam czatuje sam właściciel konta), korzystamy
     z argumentu i logujemy ostrzeżenie. W produkcji można to wyłączyć i odrzucać rezerwację bez zaufanej tożsamości.
     */
    @McpTool(name = "reserveBook", title = "Reserve a book",
            description = """
                    Reserve one copy of a book for the reader. Decreases the number of available copies by one
                    and returns the reservation number. Always check availability with checkAvailability first
                    and use the exact title returned by searchBooks.""",
            annotations = @McpAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public Reservation reserveBook(
            @McpToolParam(description = "Exact book title as returned by searchBooks") String title,
            @McpToolParam(required = false, description = "Full name of the reader. Ignored when the client provides an authenticated reader.") String readerName,
            McpMeta meta) {
        LOGGER.info("[TOOL] reserveBook(title={}, readerName={}, meta={})", title, readerName, meta == null ? null : meta.meta());
        requireText(title, "title");
        var reader = trustedReader(meta);
        if (reader == null) {
            LOGGER.warn("[TOOL] reserveBook: no trusted reader in _meta, falling back to the readerName argument");
            reader = readerName;
        }
        requireText(reader, "readerName");
        var reservation = catalog.reserve(title, reader);
        LOGGER.info("[TOOL] reserveBook -> {}", reservation);
        return reservation;
    }

    private String trustedReader(McpMeta meta) {
        if (meta == null || meta.meta() == null) {
            return null;
        }
        return meta.get(READER_META_KEY) instanceof String reader && !reader.isBlank() ? reader : null;
    }

    private static void requireText(String value, String name) {
        if (isBlank(value)) {
            throw new LibraryException("Parameter '%s' must not be empty".formatted(name));
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

}
