package pl.training.mcpserver.library;

/**
 * Ćwiczenie 9: wynik checkAvailability. Rekord zamiast sformatowanego napisu - serwer zwraca go jako
 * structuredContent (JSON zgodny z outputSchema narzędzia) oraz jako tekst (ten sam JSON) dla starszych klientów.
 */
public record BookAvailability(String title, int availableCopies, boolean available) {
}
