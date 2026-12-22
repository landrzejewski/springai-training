package pl.training.springai.exercises.kb;

/**
 * Ćwiczenie 4: statystyki indeksowania jednego pliku.
 *
 * @param documentsRead  liczba dokumentów zwróconych przez reader (np. strony PDF, sekcje Markdown)
 * @param chunksStored   liczba fragmentów po podziale, zapisanych w bazie
 */
public record FileStats(DocType docType, int documentsRead, int chunksStored) {
}
