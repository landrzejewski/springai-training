package pl.training.springai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
public class RagController {

    private static final int DEFAULT_TOP_K = 5;
    private static final double DEFAULT_SIMILARITY_THRESHOLD = 0.2;

    private final ChatModel chatModel;
    private final SimpleVectorStore simpleVectorStore;

    public RagController(ChatModel chatModel, SimpleVectorStore simpleVectorStore) {
        this.chatModel = chatModel;
        this.simpleVectorStore = simpleVectorStore;
    }

    private VectorStore getVectorStore(String name) {
        return "simple".equals(name) ? simpleVectorStore : null;
    }

    private VectorStoreDocumentRetriever getDocumentRetriever(VectorStore vectorStore, int topK, double similarityThreshold) {
        return VectorStoreDocumentRetriever.builder()
                .vectorStore(vectorStore)
                .topK(topK)
                .similarityThreshold(similarityThreshold)
                .build();
    }

    @PostMapping("basic-rag-query")
    public Flux<String> basicRagQuery(@RequestBody String text, @RequestParam(defaultValue = "simple") String storeName) {
        var store = getVectorStore(storeName);
        var retriever = getDocumentRetriever(store, DEFAULT_TOP_K, DEFAULT_SIMILARITY_THRESHOLD);
        var retrieverAdvisor = RetrievalAugmentationAdvisor.builder()
                .documentRetriever(retriever)
                .build();
        return ChatClient.builder(chatModel)
                .defaultAdvisors(retrieverAdvisor)
                .build()
                .prompt(text)
                .stream()
                .content();
    }


}
