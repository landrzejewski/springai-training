package pl.training.springai.exercises.kb;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.document.DocumentReader;
import org.springframework.ai.model.transformer.KeywordMetadataEnricher;
import org.springframework.ai.reader.TextReader;
import org.springframework.ai.reader.jsoup.JsoupDocumentReader;
import org.springframework.ai.reader.jsoup.config.JsoupDocumentReaderConfig;
import org.springframework.ai.reader.markdown.MarkdownDocumentReader;
import org.springframework.ai.reader.markdown.config.MarkdownDocumentReaderConfig;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static pl.training.springai.exercises.kb.KnowledgeBaseMetadata.*;

/**
 * Ćwiczenie 4: pipeline ETL bazy wiedzy sklepu.
 * <pre>
 *   Extract   - reader dobrany do formatu pliku (PDF, Markdown, TXT, HTML)
 *   Transform - metadane (source, docType, version) + podział na fragmenty (+ opcjonalnie słowa kluczowe)
 *   Load      - zapis do PgVectorStore (embedding każdego fragmentu) i usunięcie starych wersji pliku
 * </pre>
 * Etapy Extract i Transform są wydzielone z {@link #ingest(IngestionOptions)}, dzięki czemu {@link #preview(IngestionOptions)}
 * pokazuje dokładnie to samo, co trafiłoby do bazy, ale bez płacenia za embeddingi.
 */
@Service
public class KnowledgeBaseIngestionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(KnowledgeBaseIngestionService.class);
    private static final String KB_LOCATION = "classpath:kb/";

    /** Pliki bazy wiedzy i ich typ. LinkedHashMap - stała kolejność w statystykach. */
    public static final Map<String, DocType> SOURCES = sources();

    private final VectorStore vectorStore;
    private final ChatModel chatModel;
    private final ResourceLoader resourceLoader = new DefaultResourceLoader();

    public KnowledgeBaseIngestionService(PgVectorStore vectorStore, ChatModel chatModel) {
        this.vectorStore = vectorStore;
        this.chatModel = chatModel;
    }

    private static Map<String, DocType> sources() {
        var sources = new LinkedHashMap<String, DocType>();
        sources.put("regulamin.pdf", DocType.TERMS);
        sources.put("zwroty.md", DocType.RETURNS);
        sources.put("faq-dostawy.txt", DocType.FAQ);
        sources.put("cennik-wysylek.html", DocType.SHIPPING);
        return sources;
    }

    // ---------------------------------------------------------------- Load

    public IngestionReport ingest(IngestionOptions options) {
        var start = System.currentTimeMillis();
        var version = Instant.now().toString();
        var stats = new LinkedHashMap<String, FileStats>();
        SOURCES.forEach((fileName, docType) -> {
            var documents = extract(fileName, docType, version);
            var chunks = transform(documents, docType, options);
            replace(fileName, version, chunks);
            stats.put(fileName, new FileStats(docType, documents.size(), chunks.size()));
            LOGGER.info("[KB] {}: {} documents -> {} chunks", fileName, documents.size(), chunks.size());
        });
        var total = stats.values().stream().mapToInt(FileStats::chunksStored).sum();
        return new IngestionReport(version, options, stats, total, System.currentTimeMillis() - start);
    }

    /*
     Brak duplikatów (krok 4). Bez tego każde wywołanie /kb/ingest dokłada kolejny komplet wierszy, bo
     Document dostaje nowy, losowy UUID, a PgVectorStore robi INSERT ... ON CONFLICT (id), czyli konfliktu nigdy nie ma.

     Kolejność "najpierw dodaj nowe, potem usuń stare" (zamiast "usuń, potem dodaj") sprawia, że:
     - przez cały czas w bazie jest jakaś wersja dokumentu (brak okna, w którym wyszukiwanie nic nie znajduje),
     - jeśli embedding się nie powiedzie (wyjątek w add), stare fragmenty zostają nietknięte.
     Stare fragmenty rozpoznajemy po metadanej version różnej od bieżącej.
     */
    private void replace(String fileName, String version, List<Document> chunks) {
        vectorStore.add(chunks);
        var filter = new FilterExpressionBuilder();
        vectorStore.delete(filter.and(
                filter.eq(SOURCE, fileName),
                filter.ne(VERSION, version)).build());
    }

    /**
     * Usuwa z bazy wszystkie fragmenty bazy wiedzy (np. przed eksperymentem z innym chunkSize).
     */
    public void clear() {
        vectorStore.delete(DocType.KNOWLEDGE_BASE_FILTER);
    }

    // ---------------------------------------------------------------- Preview (Extract + Transform)

    public List<ChunkPreview> preview(IngestionOptions options) {
        var version = Instant.now().toString();
        return SOURCES.entrySet().stream()
                .flatMap(source -> transform(extract(source.getKey(), source.getValue(), version), source.getValue(), options).stream())
                .map(chunk -> new ChunkPreview(
                        (String) chunk.getMetadata().get(SOURCE),
                        chunk.getText().length(),
                        abbreviate(chunk.getText()),
                        chunk.getMetadata()))
                .toList();
    }

    // ---------------------------------------------------------------- Extract

    List<Document> extract(String fileName, DocType docType, String version) {
        var resource = resourceLoader.getResource(KB_LOCATION + fileName);
        return readerFor(fileName, resource).get().stream()
                .filter(document -> document.getText() != null && !document.getText().isBlank())
                .map(document -> withMetadata(document, fileName, docType, version))
                .toList();
    }

    private DocumentReader readerFor(String fileName, Resource resource) {
        var extension = fileName.substring(fileName.lastIndexOf('.') + 1);
        return switch (extension) {
            // jeden Document na stronę; metadane page_number, file_name
            case "pdf" -> new PagePdfDocumentReader(resource);
            // jeden Document na sekcję z nagłówkiem; nagłówek trafia do metadanej "title"
            case "md" -> new MarkdownDocumentReader(resource, MarkdownDocumentReaderConfig.builder()
                    .withIncludeCodeBlock(true)
                    .withIncludeBlockquote(true)
                    .build());
            case "txt" -> new TextReader(resource);
            // Każdy wiersz tabeli w osobnej linii: domyślnie (selector "body") cała tabela byłaby jedną długą linią,
            // a splitter nie miałby gdzie jej sensownie przeciąć.
            case "html" -> new JsoupDocumentReader(resource, JsoupDocumentReaderConfig.builder()
                    .selector("h1, p, tr")
                    .separator("\n")
                    .build());
            default -> throw new IllegalArgumentException("Unsupported knowledge base file: " + fileName);
        };
    }

    private Document withMetadata(Document document, String fileName, DocType docType, String version) {
        var metadata = new HashMap<>(document.getMetadata());
        metadata.put(SOURCE, fileName);
        metadata.put(DOC_TYPE, docType.name());
        metadata.put(VERSION, version);
        return new Document(document.getText(), metadata);
    }

    // ---------------------------------------------------------------- Transform

    List<Document> transform(List<Document> documents, DocType docType, IngestionOptions options) {
        List<Document> chunks = options.faqSplitter() && docType == DocType.FAQ
                ? new FaqDocumentTransformer().apply(documents)
                : splitter(options.chunkSize()).apply(documents);
        if (options.keywords()) {
            // Dla chętnych: jedno wywołanie modelu na każdy fragment - dlatego tylko na żądanie
            chunks = KeywordMetadataEnricher.builder(chatModel).keywordCount(5).build().apply(chunks);
        }
        return chunks;
    }

    private TokenTextSplitter splitter(int chunkSize) {
        return TokenTextSplitter.builder()
                .withChunkSize(chunkSize)
                // przy małym chunkSize domyślne 350 znaków wymuszałoby fragmenty większe niż zamówione
                .withMinChunkSizeChars(Math.min(350, chunkSize * 2))
                .withMinChunkLengthToEmbed(10)
                .withKeepSeparator(true)
                .build();
    }

    private String abbreviate(String text) {
        return text.length() <= 200 ? text : text.substring(0, 200) + "...";
    }

}
