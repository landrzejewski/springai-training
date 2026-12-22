package pl.training.springai.exercises.library;

import org.springframework.stereotype.Component;
import pl.training.springai.model.Book;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Ćwiczenie 3: katalog książek w pamięci, z liczbą dostępnych egzemplarzy.
 */
@Component
public class BookRepository {

    private final Map<String, Book> books = new ConcurrentHashMap<>();
    private final Map<String, Integer> availableCopies = new ConcurrentHashMap<>();

    public BookRepository() {
        add(new Book("Stanisław Lem", "Solaris", "Kontakt z obcą, oceaniczną inteligencją", 1961), 3);
        add(new Book("Stanisław Lem", "Cyberiada", "Opowieści o konstruktorach Trurlu i Klapaucjuszu", 1965), 1);
        add(new Book("Stanisław Lem", "Niezwyciężony", "Załoga statku kontra mechaniczna ewolucja", 1964), 0);
        add(new Book("Stanisław Lem", "Głos Pana", "Naukowcy próbują odczytać sygnał z kosmosu", 1968), 2);
        add(new Book("Andrzej Sapkowski", "Ostatnie życzenie", "Opowiadania o wiedźminie Geralcie", 1993), 4);
        add(new Book("Andrzej Sapkowski", "Miecz przeznaczenia", "Drugi zbiór opowiadań wiedźmińskich", 1992), 2);
        add(new Book("Andrzej Sapkowski", "Krew elfów", "Pierwszy tom sagi o wiedźminie", 1994), 0);
        add(new Book("Olga Tokarczuk", "Bieguni", "Powieść o podróżowaniu i ruchu", 2007), 2);
        add(new Book("Olga Tokarczuk", "Księgi Jakubowe", "Epicka opowieść o Jakubie Franku", 2014), 1);
        add(new Book("Olga Tokarczuk", "Empuzjon", "Horror przyrodoleczniczy w Görbersdorfie", 2022), 3);
        add(new Book("George Orwell", "Rok 1984", "Antyutopia o totalitarnym państwie", 1949), 5);
        add(new Book("George Orwell", "Folwark zwierzęcy", "Satyra polityczna w formie bajki", 1945), 2);
        add(new Book("Jacek Dukaj", "Lód", "Alternatywna historia w zamarzniętej Europie", 2007), 1);
        add(new Book("Szczepan Twardoch", "Król", "Gangsterska Warszawa lat 30.", 2016), 2);
        add(new Book("Wit Szostak", "Cudze słowa", "Powieść o bracie i języku", 2023), 1);
        // Ćwiczenie 6: książki techniczne z books-catalog.json - oba źródła opisują te same tytuły
        add(new Book("Robert C. Martin", "Clean Code", "Podręcznik pisania czytelnego kodu", 2008), 2);
        add(new Book("Gang of Four", "Design Patterns: Elements of Reusable Object-Oriented Software", "23 klasyczne wzorce projektowe", 1994), 1);
        add(new Book("David Thomas, Andrew Hunt", "The Pragmatic Programmer", "Praktyczne porady dla programistów", 2019), 3);
        add(new Book("Joshua Bloch", "Effective Java", "Dobre praktyki programowania w Javie", 2018), 0);
        add(new Book("Eric Evans", "Domain-Driven Design", "Modelowanie złożonych domen biznesowych", 2003), 1);
        add(new Book("Sam Newman", "Building Microservices", "Projektowanie systemów mikroserwisowych", 2021), 2);
        add(new Book("Gene Kim", "The Phoenix Project", "Powieść o IT i DevOps", 2013), 1);
        add(new Book("Nicole Forsgren, Jez Humble, Gene Kim", "Accelerate", "Badania nad efektywnością zespołów IT", 2018), 2);
        add(new Book("Chris Richardson", "Microservices Patterns", "Wzorce architektury mikroserwisów", 2018), 0);
        add(new Book("Sam Newman", "Monolith to Microservices", "Migracja monolitu do mikroserwisów", 2019), 1);
        add(new Book("Martin Kleppmann", "Designing Data-Intensive Applications", "Systemy rozproszone i bazy danych", 2017), 2);
        add(new Book("Michael T. Nygard", "Release It!", "Stabilność oprogramowania produkcyjnego", 2018), 1);
        add(new Book("Martin Fowler", "Refactoring", "Katalog refaktoryzacji", 2018), 3);
    }

    private void add(Book book, int copies) {
        books.put(key(book.title()), book);
        availableCopies.put(key(book.title()), copies);
    }

    public List<Book> findBy(Predicate<Book> predicate) {
        return books.values().stream()
                .filter(predicate)
                .sorted(Comparator.comparing(Book::publicationYear))
                .toList();
    }

    public Optional<Book> findByTitle(String title) {
        return Optional.ofNullable(books.get(key(title)));
    }

    public Optional<Integer> getAvailableCopies(String title) {
        return Optional.ofNullable(availableCopies.get(key(title)));
    }

    /**
     * Atomowo zmniejsza liczbę egzemplarzy o 1.
     *
     * @return true, jeśli udało się zarezerwować egzemplarz
     */
    public boolean decrementCopies(String title) {
        var reserved = new boolean[1];
        availableCopies.computeIfPresent(key(title), (_, copies) -> {
            if (copies > 0) {
                reserved[0] = true;
                return copies - 1;
            }
            return copies;
        });
        return reserved[0];
    }

    private String key(String title) {
        return title == null ? "" : title.trim().toLowerCase();
    }

}
