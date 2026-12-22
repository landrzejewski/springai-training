package pl.training.springai.exercises.support;

import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.postretrieval.document.DocumentPostProcessor;

import java.util.HashMap;
import java.util.List;

import static pl.training.springai.exercises.kb.KnowledgeBaseMetadata.SOURCE;

/**
 * Limits the number of chunks from one file, so that a long document does not push out the others.
 * Documents arrive sorted by similarity, so the best ones of each file are kept.
 */
public class MaxPerSourceDocumentPostProcessor implements DocumentPostProcessor {

    private final int maxPerSource;

    public MaxPerSourceDocumentPostProcessor(int maxPerSource) {
        this.maxPerSource = maxPerSource;
    }

    @Override
    public List<Document> process(Query query, List<Document> documents) {
        var counters = new HashMap<Object, Integer>();
        return documents.stream()
                .filter(document -> counters.merge(document.getMetadata().get(SOURCE), 1, Integer::sum) <= maxPerSource)
                .toList();
    }

}
