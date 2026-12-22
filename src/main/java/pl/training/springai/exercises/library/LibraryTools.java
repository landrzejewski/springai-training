package pl.training.springai.exercises.library;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import pl.training.springai.model.Book;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Ćwiczenie 3: narzędzia udostępniane modelowi.
 */
@Component
public class LibraryTools {

    public static final String READER_CONTEXT_KEY = "reader";

    private static final Logger LOGGER = LoggerFactory.getLogger(LibraryTools.class);

    private final BookRepository bookRepository;
    private final AtomicInteger reservationCounter = new AtomicInteger(1000);

    public LibraryTools(BookRepository bookRepository) {
        this.bookRepository = bookRepository;
    }

    @Tool(description = """
            Find books in the library catalog written by a given author.
            Use when the user asks which books by a given author the library has.
            Matching is case-insensitive and partial (e.g. 'Lem' matches 'Stanisław Lem').""")
    public List<Book> findBooksByAuthor(
            @ToolParam(description = "Author name or part of it, e.g. 'Lem' or 'Olga Tokarczuk'") String author) {
        LOGGER.info("[TOOL] findBooksByAuthor(author={})", author);
        var query = author.trim().toLowerCase();
        return bookRepository.findBy(book -> book.author().toLowerCase().contains(query));
    }

    @Tool(description = """
            Find books in the library catalog published between two years (inclusive).
            Use when the user asks about books from a given period, e.g. 'books from the 90s' or 'published in the last 5 years'.
            For relative periods first get the current date with getCurrentDateTime.""")
    public List<Book> findBooksByYearRange(
            @ToolParam(description = "First publication year of the range, inclusive") int from,
            @ToolParam(description = "Last publication year of the range, inclusive") int to) {
        LOGGER.info("[TOOL] findBooksByYearRange(from={}, to={})", from, to);
        return bookRepository.findBy(book -> book.publicationYear() >= from && book.publicationYear() <= to);
    }

    // Dla chętnych: @Tool(returnDirect = true, ...) - wynik trafia od razu do użytkownika, z pominięciem modelu
    @Tool(description = """
            Check how many copies of a book with the given exact title are currently available for borrowing.
            Use before every reservation and when the user asks if a book is available.""")
    public String checkAvailability(
            @ToolParam(description = "Exact book title as returned by the catalog search tools") String title) {
        LOGGER.info("[TOOL] checkAvailability(title={})", title);
        return bookRepository.getAvailableCopies(title)
                .map(copies -> "Available copies of '%s': %d".formatted(title, copies))
                .orElse("The library catalog does not contain a book titled '%s'".formatted(title));
    }

    /*
     Nazwisko czytelnika z ToolContext (ustawione przez backend, np. z nagłówka HTTP) ma pierwszeństwo przed
     argumentem readerName podanym przez model - użytkownik nie może się podszyć pod inną osobę
     ("zarezerwuj na nazwisko Kowalski"), bo ToolContext nie jest widoczny dla modelu i nie zależy od promptu.

     Błąd (brak tytułu / egzemplarzy) zgłaszamy wyjątkiem. Domyślny DefaultToolExecutionExceptionProcessor
     zamienia go na wynik narzędzia z komunikatem wyjątku, więc model dostaje czytelny tekst i przekazuje go
     użytkownikowi (dlatego komunikat jest zrozumiały).
     */
    @Tool(description = """
            Reserve one copy of a book for a reader. Decreases the number of available copies by one
            and returns a reservation number. Always check availability with checkAvailability first.""")
    public String reserveBook(
            @ToolParam(description = "Exact book title as returned by the catalog search tools") String title,
            @ToolParam(description = "Full name of the reader making the reservation", required = false) String readerName,
            ToolContext toolContext) {
        LOGGER.info("[TOOL] reserveBook(title={}, readerName={})", title, readerName);
        var reader = readerFromContext(toolContext);
        if (reader == null) {
            reader = readerName;
        }
        if (reader == null || reader.isBlank()) {
            throw new ReservationException("Reader name is required to make a reservation. Ask the user for it.");
        }
        if (bookRepository.findByTitle(title).isEmpty()) {
            throw new ReservationException("The library catalog does not contain a book titled '%s'".formatted(title));
        }
        if (!bookRepository.decrementCopies(title)) {
            throw new ReservationException("No copies of '%s' are currently available, reservation is not possible".formatted(title));
        }
        var reservationNumber = "RES-" + reservationCounter.incrementAndGet();
        LOGGER.info("[TOOL] reserveBook -> {} for {}", reservationNumber, reader);
        return "Reservation %s for '%s' created for reader %s".formatted(reservationNumber, title, reader);
    }

    @Tool(description = "Get the current date and time. Use when the question depends on today's date, e.g. 'books from the last 5 years'.")
    public String getCurrentDateTime() {
        LOGGER.info("[TOOL] getCurrentDateTime()");
        return ZonedDateTime.now().toString();
    }

    private String readerFromContext(ToolContext toolContext) {
        if (toolContext == null || toolContext.getContext() == null) {
            return null;
        }
        return toolContext.getContext().get(READER_CONTEXT_KEY) instanceof String reader && !reader.isBlank() ? reader : null;
    }

}
