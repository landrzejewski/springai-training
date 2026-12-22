package pl.training.springai.exercises.kb;

import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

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
