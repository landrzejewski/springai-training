package pl.training.springai.controller;

import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Shows what embeddings are for: sentences with a similar meaning have vectors pointing in a similar direction.
 * Scores from different models should not be compared with each other.
 */
@RestController
@RequestMapping("embeddings")
public class EmbeddingController {

    private static final int PREVIEW_LENGTH = 5;

    private final OllamaEmbeddingModel ollamaEmbeddingModel;
    private final OpenAiEmbeddingModel openAiEmbeddingModel;

    public EmbeddingController(OllamaEmbeddingModel ollamaEmbeddingModel, OpenAiEmbeddingModel openAiEmbeddingModel) {
        this.ollamaEmbeddingModel = ollamaEmbeddingModel;
        this.openAiEmbeddingModel = openAiEmbeddingModel;
    }

    @PostMapping("similarity")
    public SimilarityReport similarity(@RequestBody List<String> sentences,
                                       @RequestParam(defaultValue = "ollama") String model) {
        if (sentences.size() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least two sentences are required");
        }
        EmbeddingModel embeddingModel = "openai".equals(model) ? openAiEmbeddingModel : ollamaEmbeddingModel;
        var response = embeddingModel.call(new EmbeddingRequest(sentences, null));
        var vectors = response.getResults().stream().map(Embedding::getOutput).toList();
        var reference = vectors.getFirst();
        var scores = IntStream.range(1, sentences.size())
                .mapToObj(index -> new SentenceScore(sentences.get(index), cosineSimilarity(reference, vectors.get(index))))
                .toList();
        return new SimilarityReport(response.getMetadata().getModel(), reference.length,
                Arrays.copyOf(reference, PREVIEW_LENGTH), sentences.getFirst(), scores);
    }

    /**
     * The measure used by the vector stores: 1 means the same direction, values near 0 mean unrelated texts.
     */
    static double cosineSimilarity(float[] first, float[] second) {
        var dotProduct = 0.0;
        var firstNorm = 0.0;
        var secondNorm = 0.0;
        for (int index = 0; index < first.length; index++) {
            dotProduct += first[index] * second[index];
            firstNorm += first[index] * first[index];
            secondNorm += second[index] * second[index];
        }
        return dotProduct / (Math.sqrt(firstNorm) * Math.sqrt(secondNorm));
    }

    public record SimilarityReport(String model, int dimensions, float[] vectorPreview, String reference,
                                   List<SentenceScore> scores) {
    }

    public record SentenceScore(String sentence, double cosineSimilarity) {
    }

}
