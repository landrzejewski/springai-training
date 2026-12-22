package pl.training.springai.controller;

import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.model.transformer.KeywordMetadataEnricher;
import org.springframework.ai.model.transformer.SummaryMetadataEnricher;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.reader.ExtractedTextFormatter;
import org.springframework.ai.reader.TextReader;
import org.springframework.ai.reader.jsoup.JsoupDocumentReader;
import org.springframework.ai.reader.jsoup.config.JsoupDocumentReaderConfig;
import org.springframework.ai.reader.markdown.MarkdownDocumentReader;
import org.springframework.ai.reader.markdown.config.MarkdownDocumentReaderConfig;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.pdf.config.PdfDocumentReaderConfig;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.ai.writer.FileDocumentWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import pl.training.springai.AppConfig;
import pl.training.springai.rag.CompanyDocumentStore;
import pl.training.springai.rag.Department;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * ETL for company documents: extract (a reader for each format), transform (split, enrich), load (vector store).
 * The {@code read-*}, {@code split} and {@code enrich} endpoints only show the result of a step;
 * the {@code ingest-*} endpoints run the whole pipeline and write to the store.
 */
@RestController
public class EtlController {

    private static final Path DUMP_DIRECTORY = Path.of("target");
    // Chunks with fewer characters are dropped, as they carry no useful meaning
    private static final int MIN_CHUNK_LENGTH_TO_EMBED = 20;
    private static final int PREVIEW_LENGTH = 180;
    // Header and footer repeated on every page would add noise to each embedding
    private static final int PDF_HEADER_LINES = 2;
    private static final int PDF_FOOTER_LINES = 1;

    // The default templates of the enrichers are in English and produce English metadata for Polish documents
    private static final String KEYWORDS_TEMPLATE = """
            Fragment protokołu ze spotkania:
            {context_str}

            Podaj 5 słów kluczowych, po których pracownik będzie szukał tego fragmentu.
            Zwróć wyłącznie słowa kluczowe po polsku, oddzielone przecinkami.""";

    private static final String SUMMARY_TEMPLATE = """
            Fragment protokołu ze spotkania:
            {context_str}

            Streść go po polsku w jednym lub dwóch zdaniach. Zachowaj ustalenia, osoby odpowiedzialne i terminy.""";

    private final OpenAiChatModel chatModel;
    private final PgVectorStore pgVectorStore;
    private final CompanyDocumentStore documentStore;
    private final AppConfig appConfig;
    private final Resource remoteWorkPolicy;
    private final Resource travelPolicy;
    private final Resource itKnowledgeBase;
    private final Resource meetingMinutes;

    public EtlController(OpenAiChatModel chatModel, PgVectorStore pgVectorStore, CompanyDocumentStore documentStore, AppConfig appConfig,
                         @Value("classpath:docs/polityka-pracy-zdalnej.md") Resource remoteWorkPolicy,
                         @Value("classpath:docs/regulamin-podrozy-sluzbowych.pdf") Resource travelPolicy,
                         @Value("classpath:docs/baza-wiedzy-it.html") Resource itKnowledgeBase,
                         @Value("classpath:docs/protokol-spotkania-crm.txt") Resource meetingMinutes) {
        this.chatModel = chatModel;
        this.pgVectorStore = pgVectorStore;
        this.documentStore = documentStore;
        this.appConfig = appConfig;
        this.remoteWorkPolicy = remoteWorkPolicy;
        this.travelPolicy = travelPolicy;
        this.itKnowledgeBase = itKnowledgeBase;
        this.meetingMinutes = meetingMinutes;
    }

    @PostMapping("init-pgvector")
    public void initPgVector() {
        appConfig.initPgVector(pgVectorStore);
    }

    @GetMapping("read-markdown")
    public List<Map<String, Object>> readMarkdown() {
        return describe(extractRemoteWorkPolicy());
    }

    @GetMapping("read-pdf")
    public List<Map<String, Object>> readPdf(@RequestParam(defaultValue = "1") int fromPage,
                                             @RequestParam(defaultValue = "3") int toPage) {
        return describe(extractTravelPolicy(pdfConfig().addPageRange(fromPage, toPage).build()));
    }

    @GetMapping("read-html")
    public List<Map<String, Object>> readHtml(@RequestParam(defaultValue = "article.kb") String selector) {
        return describe(extractItKnowledgeBase(selector));
    }

    @PostMapping(value = "read-tika", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public List<Map<String, Object>> readTika(@RequestParam MultipartFile file) {
        return describe(extractWithTika(file));
    }

    @GetMapping("split")
    public List<Map<String, Object>> split(@RequestParam(defaultValue = "200") int chunkSize,
                                           @RequestParam(defaultValue = "0") int chunkOverlap) {
        return describe(splitter(chunkSize, chunkOverlap).apply(new TextReader(meetingMinutes).get()));
    }

    /**
     * Adds keywords and a summary to the metadata of each chunk. Costs two model calls per chunk, so it pays off
     * only when the metadata is really used, e.g. for filtering or in the embedded text.
     */
    @GetMapping("enrich")
    public List<Map<String, Object>> enrich() {
        var chunks = splitter(200, 0).apply(new TextReader(meetingMinutes).get());
        var keywordEnricher = KeywordMetadataEnricher.builder(chatModel)
                .keywordsTemplate(new PromptTemplate(KEYWORDS_TEMPLATE))
                .build();
        var summaryEnricher = new SummaryMetadataEnricher(chatModel,
                List.of(SummaryMetadataEnricher.SummaryType.CURRENT),
                SUMMARY_TEMPLATE,
                MetadataMode.ALL);
        return describe(summaryEnricher.apply(keywordEnricher.apply(chunks)));
    }

    @PostMapping("dump")
    public Map<String, Object> dump(@RequestParam(defaultValue = "etl-dump.txt") String fileName) {
        // fileName comes from the request: normalize and check it, so that "../" cannot point outside the target
        // directory
        var file = DUMP_DIRECTORY.resolve(fileName).normalize();
        if (!file.startsWith(DUMP_DIRECTORY) || file.equals(DUMP_DIRECTORY)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "fileName must point to a file inside the target directory");
        }
        var chunks = splitter(300, 0).apply(new TextReader(meetingMinutes).get());
        // A file instead of a vector store: an easy way to check the chunks before paying for embeddings
        new FileDocumentWriter(file.toString(), true, MetadataMode.ALL, false).accept(chunks);
        return Map.of("file", file.toString(), "chunks", chunks.size());
    }

    @PostMapping("ingest")
    public IngestionResult ingest(@RequestParam(defaultValue = "300") int chunkSize,
                                  @RequestParam(defaultValue = "pgvector") String storeType) {
        return store(extractRemoteWorkPolicy(), sourceOf(remoteWorkPolicy), Department.HR, splitter(chunkSize, 0), storeType);
    }

    /**
     * Smaller chunks, because the regulations consist of short, precise paragraphs. The overlap repeats the end of one
     * chunk at the start of the next, so a rule cut in half can still be found.
     */
    @PostMapping("ingest-pdf")
    public IngestionResult ingestPdf(@RequestParam(defaultValue = "150") int chunkSize,
                                     @RequestParam(defaultValue = "30") int chunkOverlap,
                                     @RequestParam(defaultValue = "pgvector") String storeType) {
        return store(extractTravelPolicy(pdfConfig().build()), sourceOf(travelPolicy), Department.FINANCE,
                splitter(chunkSize, chunkOverlap), storeType);
    }

    @PostMapping("ingest-html")
    public IngestionResult ingestHtml(@RequestParam(defaultValue = "300") int chunkSize,
                                      @RequestParam(defaultValue = "pgvector") String storeType) {
        return store(extractItKnowledgeBase("article.kb"), sourceOf(itKnowledgeBase), Department.IT, splitter(chunkSize, 0), storeType);
    }

    /**
     * Accepts files of any type supported by Tika, e.g. DOCX, PPTX, ODT or RTF.
     */
    @PostMapping(value = "ingest-tika", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public IngestionResult ingestTika(@RequestParam MultipartFile file,
                                      @RequestParam Department department,
                                      @RequestParam(defaultValue = "300") int chunkSize,
                                      @RequestParam(defaultValue = "pgvector") String storeType) {
        return store(extractWithTika(file), sourceOf(file.getResource()), department, splitter(chunkSize, 0), storeType);
    }

    @DeleteMapping("documents")
    public void deleteDocument(@RequestParam String source, @RequestParam(defaultValue = "pgvector") String storeType) {
        documentStore.delete(storeType, source);
    }

    private List<Document> extractRemoteWorkPolicy() {
        var config = MarkdownDocumentReaderConfig.builder()
                // A horizontal rule (---) starts a new document; headers go to the metadata
                .withHorizontalRuleCreateDocument(true)
                .withIncludeCodeBlock(false)
                .withIncludeBlockquote(false)
                .build();
        return new MarkdownDocumentReader(remoteWorkPolicy, config).get();
    }

    private List<Document> extractTravelPolicy(PdfDocumentReaderConfig config) {
        return new PagePdfDocumentReader(travelPolicy, config).get();
    }

    private static PdfDocumentReaderConfig.Builder pdfConfig() {
        return PdfDocumentReaderConfig.builder()
                // One document per page keeps the page number in the metadata, which is later used in citations
                .withPagesPerDocument(1)
                // The reader keeps the page layout: remove the header, the footer and the indentation
                .withPageExtractedTextFormatter(ExtractedTextFormatter.builder()
                        .withNumberOfTopTextLinesToDelete(PDF_HEADER_LINES)
                        .withNumberOfBottomTextLinesToDelete(PDF_FOOTER_LINES)
                        .withLeftAlignment(true)
                        .build());
    }

    private List<Document> extractItKnowledgeBase(String selector) {
        var config = JsoupDocumentReaderConfig.builder()
                // Only the articles, without menus and footers; each one becomes a separate document
                .selector(selector)
                .groupByElement(true)
                .metadataTags(List.of("description", "keywords"))
                .build();
        return new JsoupDocumentReader(itKnowledgeBase, config).get();
    }

    /**
     * Tika detects the format itself, but returns the whole file as one plain document, without pages or headings.
     * Prefer a dedicated reader when the structure matters.
     */
    private List<Document> extractWithTika(MultipartFile file) {
        var documents = new TikaDocumentReader(file.getResource()).get().stream()
                .filter(document -> document.getText() != null && !document.getText().isBlank())
                .toList();
        if (documents.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "No text could be extracted from the file");
        }
        return documents;
    }

    /**
     * Sizes are in tokens. Small chunks give precise search results, large ones give the model more context.
     */
    private TokenTextSplitter splitter(int chunkSize, int chunkOverlap) {
        return TokenTextSplitter.builder()
                .withChunkSize(chunkSize)
                .withChunkOverlap(chunkOverlap)
                .withMinChunkLengthToEmbed(MIN_CHUNK_LENGTH_TO_EMBED)
                .build();
    }

    private IngestionResult store(List<Document> documents, String source, Department department, TokenTextSplitter splitter, String storeType) {
        var chunks = splitter.apply(documents);
        documentStore.replace(storeType, source, department, chunks);
        return new IngestionResult(source, department, documents.size(), chunks.size());
    }

    private static String sourceOf(Resource resource) {
        var fileName = resource.getFilename();
        if (fileName == null || fileName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The file name is required");
        }
        return fileName;
    }

    private static List<Map<String, Object>> describe(List<Document> documents) {
        return documents.stream()
                .map(document -> Map.<String, Object>of(
                        "length", document.getText() == null ? 0 : document.getText().length(),
                        "text", abbreviate(document.getText()),
                        "metadata", document.getMetadata()))
                .toList();
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= PREVIEW_LENGTH ? text : text.substring(0, PREVIEW_LENGTH) + "...";
    }

    public record IngestionResult(String source, Department department, int documentsRead, int chunksStored) {
    }

}
