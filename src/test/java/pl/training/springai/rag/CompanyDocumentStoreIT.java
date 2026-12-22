package pl.training.springai.rag;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs against a real pgvector in a container (needs Docker) with {@code ./mvnw verify}.
 */
@Testcontainers
class CompanyDocumentStoreIT {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg18").asCompatibleSubstituteFor("postgres"));

    private static PgVectorStore pgVectorStore;

    private CompanyDocumentStore documentStore;

    @BeforeAll
    static void createVectorStore() {
        var dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        pgVectorStore = PgVectorStore.builder(new JdbcTemplate(dataSource), new HashingEmbeddingModel())
                .dimensions(HashingEmbeddingModel.DIMENSIONS)
                .initializeSchema(true)
                .build();
        pgVectorStore.afterPropertiesSet();
    }

    @BeforeEach
    void storeDocuments() {
        documentStore = new CompanyDocumentStore(SimpleVectorStore.builder(new HashingEmbeddingModel()).build(), pgVectorStore);
        for (var storeType : List.of("pgvector", "simple")) {
            documentStore.replace(storeType, "travel.pdf", Department.FINANCE, List.of(new Document("hotel limit in Berlin")));
            documentStore.replace(storeType, "remote.md", Department.HR, List.of(new Document("remote work limit")));
        }
    }

    @Test
    void replacesPreviousVersionOfDocument() {
        for (var storeType : List.of("pgvector", "simple")) {
            documentStore.replace(storeType, "travel.pdf", Department.FINANCE, List.of(new Document("new hotel limit")));

            assertThat(search(storeType, CompanyDocumentStore.filter(null, "travel.pdf")))
                    .extracting(Document::getText)
                    .containsExactly("new hotel limit");
        }
    }

    @Test
    void filtersByDepartment() {
        for (var storeType : List.of("pgvector", "simple")) {
            assertThat(search(storeType, CompanyDocumentStore.filter(Department.HR, null)))
                    .extracting(document -> document.getMetadata().get(CompanyDocumentStore.SOURCE))
                    .containsExactly("remote.md");
        }
    }

    @Test
    void ranksMostSimilarDocumentFirst() {
        assertThat(search("pgvector", CompanyDocumentStore.filter(null, null)).getFirst().getText())
                .isEqualTo("hotel limit in Berlin");
    }

    private List<Document> search(String storeType, Filter.Expression filter) {
        return documentStore.vectorStore(storeType).similaritySearch(SearchRequest.builder()
                .query("hotel limit Berlin")
                .similarityThresholdAll()
                .filterExpression(filter)
                .build());
    }

}
