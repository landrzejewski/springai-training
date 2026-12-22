package pl.training.mcpserver.library;

import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import io.modelcontextprotocol.spec.McpSchema.PromptMessage;
import io.modelcontextprotocol.spec.McpSchema.Role;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.springframework.ai.mcp.annotation.McpArg;
import org.springframework.ai.mcp.annotation.McpPrompt;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Ćwiczenie 9, krok 4: prompty (szablony wybierane przez użytkownika, np. jako "slash command" w Claude Desktop).
 * Serwer jest właścicielem dobrego promptu dla swojej domeny - klienci nie muszą go kopiować.
 */
@Component
public class LibraryMcpPrompts {

    @McpPrompt(name = "recommend-books", title = "Recommend books",
            description = "Ask the assistant for book recommendations from the library catalog for a reader of a given age")
    public GetPromptResult recommendBooks(
            @McpArg(name = "genre", description = "Preferred genre, e.g. Fantasy or Science Fiction", required = true) String genre,
            @McpArg(name = "readerAge", description = "Age of the reader in years", required = false) String readerAge) {
        var age = readerAge == null || readerAge.isBlank() ? "unknown" : readerAge.trim();
        var text = """
                Recommend up to 3 books in the genre "%s" for a reader aged %s.
                Use the searchBooks tool to find candidates in the library catalog and checkAvailability to check
                which of them can be borrowed right now. Recommend only books returned by the tools, never invent titles.
                Prefer available books and say briefly why each one suits a reader of this age.
                If the catalog has nothing suitable, say so honestly.""".formatted(genre, age);
        return new GetPromptResult("Book recommendations: " + genre,
                List.of(new PromptMessage(Role.USER, new TextContent(text))));
    }

    @McpPrompt(name = "reservation-summary", title = "Reservation summary",
            description = "Summarize the reservations made in this conversation for a reader")
    public GetPromptResult reservationSummary(
            @McpArg(name = "readerName", description = "Full name of the reader", required = true) String readerName) {
        var text = """
                Prepare a short summary of the book reservations made for %s in this conversation:
                reservation numbers, titles and the pickup deadline (3 working days, see the library://rules resource).
                Do not make any new reservations.""".formatted(readerName);
        return new GetPromptResult("Reservation summary for " + readerName,
                List.of(new PromptMessage(Role.USER, new TextContent(text))));
    }

}
