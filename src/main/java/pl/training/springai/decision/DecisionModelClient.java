package pl.training.springai.decision;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
public class DecisionModelClient {

    private final RestClient restClient;
    private final String model;

    public DecisionModelClient(RestClient.Builder restClientBuilder,
                               @Value("${spring.ai.ollama.base-url:http://localhost:11434}") String baseUrl,
                               @Value("${decision.model:d1-omni:600m}") String model) {
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
        this.model = model;
    }

    public DecisionResponse decide(Object state, Map<String, Question> questions) {
        return restClient.post()
                .uri("/v1/systemone")
                .body(new DecisionRequest(model, state, questions))
                .retrieve()
                .body(DecisionResponse.class);
    }

}
