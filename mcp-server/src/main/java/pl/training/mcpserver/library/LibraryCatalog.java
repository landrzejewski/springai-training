package pl.training.mcpserver.library;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/**
 * Ćwiczenie 9, krok 1: katalog biblioteki w pamięci serwera MCP, wczytany z books-catalog.json.
 */
@Component
public class LibraryCatalog {

    public static final int MAX_ACTIVE_RESERVATIONS = 3;

    private final Map<String, Book> books = new ConcurrentHashMap<>();
    private final List<Reservation> reservations = new CopyOnWriteArrayList<>();
    private final AtomicInteger reservationCounter = new AtomicInteger(1000);

    public LibraryCatalog() {
        try (InputStream input = new ClassPathResource("books-catalog.json").getInputStream()) {
            List<Book> catalog = JsonMapper.builder().build().readValue(input, new TypeReference<>() {});
            catalog.forEach(book -> books.put(key(book.title()), book));
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot load books-catalog.json", exception);
        }
    }

    public List<Book> findAll() {
        return findBy(_ -> true);
    }

    public List<Book> findBy(Predicate<Book> predicate) {
        return books.values().stream()
                .filter(predicate)
                .sorted(Comparator.comparing(Book::year).thenComparing(Book::title))
                .toList();
    }

    public Optional<Book> findByTitle(String title) {
        return Optional.ofNullable(books.get(key(title)));
    }

    public List<Reservation> findReservations(String readerName) {
        return reservations.stream()
                .filter(reservation -> reservation.readerName().equalsIgnoreCase(readerName.trim()))
                .toList();
    }

    /**
     * Atomowo zmniejsza liczbę egzemplarzy (compute na ConcurrentHashMap) i zapisuje rezerwację.
     */
    public Reservation reserve(String title, String readerName) {
        var book = findByTitle(title)
                .orElseThrow(() -> new LibraryException("The library catalog does not contain a book titled '%s'".formatted(title)));
        if (findReservations(readerName).size() >= MAX_ACTIVE_RESERVATIONS) {
            throw new LibraryException("Reader %s already has %d active reservations, which is the limit"
                    .formatted(readerName, MAX_ACTIVE_RESERVATIONS));
        }
        var reserved = new boolean[1];
        books.computeIfPresent(key(book.title()), (_, current) -> {
            if (current.copies() > 0) {
                reserved[0] = true;
                return current.withCopies(current.copies() - 1);
            }
            return current;
        });
        if (!reserved[0]) {
            throw new LibraryException("No copies of '%s' are currently available, reservation is not possible".formatted(book.title()));
        }
        var reservation = new Reservation("RES-" + reservationCounter.incrementAndGet(), book.title(), readerName.trim(), Instant.now());
        reservations.add(reservation);
        return reservation;
    }

    private String key(String title) {
        return title == null ? "" : title.trim().toLowerCase();
    }

}
