package pl.training.springai.rag;

import org.junit.jupiter.api.Test;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PromptInjectionFilterTest {

    @Test
    void withholdsDocumentsThatCouldNotBeScreened() {
        var decisionModel = mock(DecisionModel.class);
        when(decisionModel.call(anyString(), anyMap())).thenThrow(new IllegalStateException("model unavailable"));

        var documents = new PromptInjectionFilter(decisionModel)
                .process(new Query("question"), List.of(new Document("content")));

        assertThat(documents).isEmpty();
    }

}
