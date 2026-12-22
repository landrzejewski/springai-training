package pl.training.springai.exercises.kb;

import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Ćwiczenie 4: indeksowanie bazy wiedzy sklepu.
 * <p>
 * Obserwacje dla kroku 5 (preview przy różnych chunkSize):
 * <ul>
 *     <li>50 - dużo drobnych fragmentów; pytanie z FAQ jest oddzielone od odpowiedzi, wiersze cennika od nagłówka
 *     tabeli, więc fragment "16,49 zł 1-2 dni robocze tak" traci informację, którego przewoźnika dotyczy,</li>
 *     <li>300 - zwykle jedna sekcja Markdown albo 2-3 pytania FAQ na fragment, cennik w całości,</li>
 *     <li>1000 - całe pliki w jednym fragmencie; embedding "uśrednia" wiele tematów, więc trafność wyszukiwania spada,
 *     a do kontekstu trafia dużo zbędnego tekstu.</li>
 * </ul>
 * Sekcje Markdown i strony PDF są już wstępnie pocięte przez readery, więc przy dużym chunkSize liczba fragmentów
 * nie spada poniżej liczby dokumentów zwróconych przez reader.
 */
@RestController
@RequestMapping("kb")
public class KnowledgeBaseController {

    private final KnowledgeBaseIngestionService ingestionService;

    public KnowledgeBaseController(KnowledgeBaseIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping("ingest")
    public IngestionReport ingest(@RequestParam(defaultValue = "300") int chunkSize,
                                  @RequestParam(defaultValue = "false") boolean faqSplitter,
                                  @RequestParam(defaultValue = "false") boolean keywords) {
        return ingestionService.ingest(new IngestionOptions(chunkSize, faqSplitter, keywords));
    }

    @GetMapping("preview")
    public Map<String, Object> preview(@RequestParam(defaultValue = "300") int chunkSize,
                                       @RequestParam(defaultValue = "false") boolean faqSplitter) {
        List<ChunkPreview> chunks = ingestionService.preview(new IngestionOptions(chunkSize, faqSplitter, false));
        var result = new LinkedHashMap<String, Object>();
        result.put("chunksPerFile", chunks.stream()
                .collect(Collectors.groupingBy(ChunkPreview::source, LinkedHashMap::new, Collectors.counting())));
        result.put("chunks", chunks);
        return result;
    }

    @DeleteMapping
    public void clear() {
        ingestionService.clear();
    }

}
