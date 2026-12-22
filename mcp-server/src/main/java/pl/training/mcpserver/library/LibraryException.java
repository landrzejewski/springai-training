package pl.training.mcpserver.library;

/**
 * Ćwiczenie 9: błąd "biznesowy" narzędzia. Wyjątek rzucony z metody @McpTool trafia do klienta jako
 * CallToolResult z isError = true i treścią komunikatu - model dostaje czytelny tekst i może poprawić wywołanie
 * (np. podać dokładny tytuł), zamiast dostać błąd protokołu JSON-RPC.
 */
public class LibraryException extends RuntimeException {

    public LibraryException(String message) {
        super(message);
    }

}
