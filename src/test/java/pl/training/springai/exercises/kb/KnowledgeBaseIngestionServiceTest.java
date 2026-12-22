package pl.training.springai.exercises.kb;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ćwiczenie 4: test etapów Extract + Transform bez modelu i bez bazy (preview nie potrzebuje embeddingów).
 */
class KnowledgeBaseIngestionServiceTest {

    private final KnowledgeBaseIngestionService service = new KnowledgeBaseIngestionService(null, null);

    @Test
    void preview_reads_all_files_and_adds_metadata() {
        var chunks = service.preview(new IngestionOptions(300, false, false));

        assertThat(chunks).extracting(ChunkPreview::source)
                .containsAll(KnowledgeBaseIngestionService.SOURCES.keySet());
        assertThat(chunks).allSatisfy(chunk -> assertThat(chunk.metadata())
                .containsKeys(KnowledgeBaseMetadata.SOURCE, KnowledgeBaseMetadata.DOC_TYPE, KnowledgeBaseMetadata.VERSION));
    }

    @Test
    void smaller_chunks_give_more_fragments() {
        var small = service.preview(new IngestionOptions(50, false, false)).size();
        var large = service.preview(new IngestionOptions(1000, false, false)).size();

        assertThat(small).isGreaterThan(large);
    }

    @Test
    void faq_splitter_creates_one_chunk_per_question() {
        var faqChunks = service.preview(new IngestionOptions(300, true, false)).stream()
                .filter(chunk -> chunk.source().equals("faq-dostawy.txt"))
                .toList();

        assertThat(faqChunks).hasSize(8)
                .allSatisfy(chunk -> assertThat(chunk.text()).startsWith("Pytanie:").contains("Odpowiedź:"));
    }

}
