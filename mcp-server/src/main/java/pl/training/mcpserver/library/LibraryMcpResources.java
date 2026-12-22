package pl.training.mcpserver.library;

import org.springframework.ai.mcp.annotation.McpResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

/**
 * Read-only data identified by URI. The application decides when to read it, whereas tools are called by the model.
 */
@Component
public class LibraryMcpResources {

    private static final String RULES = """
            Regulamin wypożyczeń Biblioteki Miejskiej

            1. Czytelnik może mieć jednocześnie najwyżej %d aktywne rezerwacje lub wypożyczenia.
            2. Rezerwacja czeka na odbiór 3 dni robocze, potem wygasa.
            3. Książkę wypożycza się na 30 dni. Okres można jednorazowo przedłużyć o 14 dni, jeśli nikt inny jej nie zarezerwował.
            4. Za każdy dzień zwłoki naliczana jest kara 0,50 zł za egzemplarz.
            5. Czytelnik z karą powyżej 20 zł nie może rezerwować ani wypożyczać książek do czasu jej uregulowania.
            6. Zgubioną lub zniszczoną książkę należy odkupić albo zapłacić jej równowartość.
            """.formatted(LibraryCatalog.MAX_ACTIVE_RESERVATIONS);

    private final LibraryCatalog catalog;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public LibraryMcpResources(LibraryCatalog catalog) {
        this.catalog = catalog;
    }

    @McpResource(uri = "library://catalog", name = "catalog", title = "Library catalog",
            description = "List of all book titles in the library catalog", mimeType = "application/json")
    public String catalog() {
        var titles = catalog.findAll().stream().map(Book::title).toList();
        return jsonMapper.writeValueAsString(Map.of("titles", titles));
    }

    @McpResource(uri = "library://books/{title}", name = "book", title = "Book details",
            description = "Details of a single book: author, genre, year, description and available copies", mimeType = "application/json")
    /**
     * URI template: {@code {title}} is passed as the method parameter.
     */
    public String book(String title) {
        return catalog.findByTitle(title)
                .map(jsonMapper::writeValueAsString)
                .orElseThrow(() -> new LibraryException("The library catalog does not contain a book titled '%s'".formatted(title)));
    }

    @McpResource(uri = "library://rules", name = "rules", title = "Borrowing rules",
            description = "Library borrowing rules: limits, loan period and fines", mimeType = "text/plain")
    public String rules() {
        return RULES;
    }

}
