package pl.training.springai.exercises.kb;

/**
 * Ćwiczenie 4: parametry pipeline'u indeksowania.
 *
 * @param chunkSize   docelowy rozmiar fragmentu w tokenach (TokenTextSplitter)
 * @param faqSplitter true - FAQ jest cięte po parach pytanie/odpowiedź ({@link FaqDocumentTransformer})
 * @param keywords    true - fragmenty są wzbogacane przez KeywordMetadataEnricher (1 wywołanie modelu na fragment!)
 */
public record IngestionOptions(int chunkSize, boolean faqSplitter, boolean keywords) {
}
