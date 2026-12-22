package pl.training.springai.rag;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;

/**
 * Stores chunks of company documents with metadata used for filtering and citing.
 */
@Component
public class CompanyDocumentStore {

    public static final String TYPE = "type";
    public static final String SOURCE = "source";
    public static final String DEPARTMENT = "department";

    private static final String COMPANY_DOCUMENT = "company-document";

    private final SimpleVectorStore simpleVectorStore;
    private final PgVectorStore pgVectorStore;

    public CompanyDocumentStore(SimpleVectorStore simpleVectorStore, PgVectorStore pgVectorStore) {
        this.simpleVectorStore = simpleVectorStore;
        this.pgVectorStore = pgVectorStore;
    }

    public VectorStore vectorStore(String storeType) {
        return "simple".equals(storeType) ? simpleVectorStore : pgVectorStore;
    }

    /**
     * Removes the previous version first, so ingesting a changed document again does not leave outdated chunks.
     */
    public void replace(String storeType, String source, Department department, List<Document> chunks) {
        delete(storeType, source);
        vectorStore(storeType).add(chunks.stream()
                .map(chunk -> withMetadata(chunk, source, department))
                .toList());
    }

    public void delete(String storeType, String source) {
        var filter = new FilterExpressionBuilder();
        vectorStore(storeType).delete(filter.and(filter.eq(TYPE, COMPANY_DOCUMENT), filter.eq(SOURCE, source)).build());
    }

    /**
     * Built with {@code FilterExpressionBuilder} instead of joining strings, so values from the request cannot change
     * the filter.
     */
    public static Filter.Expression filter(Department department, String source) {
        var filter = new FilterExpressionBuilder();
        var condition = filter.eq(TYPE, COMPANY_DOCUMENT);
        if (department != null) {
            condition = filter.and(condition, filter.eq(DEPARTMENT, department.name()));
        }
        if (source != null) {
            condition = filter.and(condition, filter.eq(SOURCE, source));
        }
        return condition.build();
    }

    private static Document withMetadata(Document chunk, String source, Department department) {
        var metadata = new HashMap<>(chunk.getMetadata());
        metadata.put(TYPE, COMPANY_DOCUMENT);
        metadata.put(SOURCE, source);
        metadata.put(DEPARTMENT, department.name());
        return chunk.mutate().metadata(metadata).build();
    }

}
