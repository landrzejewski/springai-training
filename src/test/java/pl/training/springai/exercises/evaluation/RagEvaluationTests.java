package pl.training.springai.exercises.evaluation;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import pl.training.springai.exercises.kb.IngestionOptions;
import pl.training.springai.exercises.kb.KnowledgeBaseIngestionService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ćwiczenie 7 (dla chętnych): ewaluacja wyszukiwania jako test. Wymaga działającej bazy (docker compose up)
 * i klucza API do modelu embeddingów, dlatego bez zmiennej API_KEY jest pomijany.
 * <p>
 * Uruchomienie: {@code API_KEY=... ./mvnw test -Dtest=RagEvaluationTests}
 */
@Tag("evaluation")
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "API_KEY", matches = ".+")
class RagEvaluationTests {

    private static final double MIN_HIT_RATE = 0.8;

    @Autowired
    private KnowledgeBaseIngestionService ingestionService;

    @Autowired
    private RagEvaluationService evaluationService;

    @BeforeAll
    void indexKnowledgeBase() {
        ingestionService.ingest(new IngestionOptions(300, true, false));
    }

    @Test
    void retrieval_hit_rate_is_above_threshold() {
        var report = evaluationService.evaluateRetrieval(5, 0.3);

        assertThat(report.hitRate())
                .as("hitRate@5, misses: %s", report.misses())
                .isGreaterThanOrEqualTo(MIN_HIT_RATE);
    }

}
