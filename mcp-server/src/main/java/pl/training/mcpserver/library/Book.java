package pl.training.mcpserver.library;

public record Book(String title, String author, String genre, int year, String description, int copies) {

    public Book withCopies(int copies) {
        return new Book(title, author, genre, year, description, copies);
    }

}
