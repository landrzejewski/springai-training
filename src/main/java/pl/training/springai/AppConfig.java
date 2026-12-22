package pl.training.springai;
import io.micrometer.observation.ObservationRegistry;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.mcp.customizer.McpClientCustomizer;
import org.springframework.ai.moderation.ModerationModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.reader.JsonReader;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.Resource;
import pl.training.springai.advisor.SafetyAdvisor;
import pl.training.springai.exercises.advisor.PiiMaskingAdvisor;
import pl.training.springai.exercises.advisor.UsageAdvisor;
import pl.training.springai.moderation.OllamaModerationModel;

import java.net.http.HttpRequest;
import java.util.HashMap;
import java.util.List;

/**
 * Central wiring of the models, chat clients and vector stores shared by the examples. Several providers are on the
 * classpath (OpenAI-compatible gateway, Ollama, Anthropic), so every interface such as {@code ChatModel} or
 * {@code EmbeddingModel} has more than one implementation. The {@code @Primary} beans at the bottom decide what
 * an injection by interface gets; examples that need a specific model inject its concrete class.
 */
@Configuration
public class AppConfig {

    public static final String BOOK_TYPE_FILTER = "type == 'book'";
    public static final String SESSION_CHAT_CLIENT = "sessionChatClient";

    private static final int SESSION_HISTORY_EVENTS = 10;

    /**
     * Default, stateless client: every request is independent. The builder is given the {@code ObservationRegistry}
     * explicitly, because {@code ChatClient.builder(chatModel)} uses a no-op registry and would produce no client or
     * advisor spans. The nulls keep the default observation conventions.
     */
    @Primary
    @Bean
    public ChatClient openAiChatClient(OpenAiChatModel chatModel, ObservationRegistry observationRegistry) {
        return ChatClient.builder(chatModel, observationRegistry, null, null)
                .defaultAdvisors(new PiiMaskingAdvisor(), new UsageAdvisor())
                .build();
    }

    /**
     * Client with conversation memory stored in Postgres. Every request must name its session with
     * {@code SessionAdvisors.session(id)}; that call only passes the id, the memory itself comes from the advisors
     * registered here.
     */
    @Bean(SESSION_CHAT_CLIENT)
    public ChatClient sessionChatClient(OpenAiChatModel chatModel, SessionService sessionService,
                                        ObservationRegistry observationRegistry) {
        return ChatClient.builder(chatModel, observationRegistry, null, null)
                .defaultAdvisors(advisorSpec -> advisorSpec
                        .advisors(SessionAdvisors.builder(sessionService)
                                // Only the newest events go to the model, which bounds the prompt size. The repository
                                // still keeps the whole history.
                                .memory(memory -> memory.eventFilter(EventFilter.lastN(SESSION_HISTORY_EVENTS)))
                                .build())
                        .advisors(new PiiMaskingAdvisor(), new UsageAdvisor()))
                .build();
    }

    /**
     * Local replacement for the OpenAI moderation endpoint, which the gateway does not offer.
     * The auto-configured one is switched off with {@code spring.ai.model.moderation: none}.
     */
    @Bean
    public ModerationModel moderationModel(OllamaChatModel chatModel) {
        return new OllamaModerationModel(chatModel, SafetyAdvisor.DEFAULT_MODEL);
    }

    @Value("classpath:books-catalog.json")
    private Resource booksCatalog;

    /**
     * In-memory store for comparison with pgvector: its content is lost on restart.
     */
    @Bean
    public SimpleVectorStore simpleVectorStore(OpenAiEmbeddingModel embeddingModel) {
        return SimpleVectorStore.builder(embeddingModel).build();
    }

    public void initPgVector(PgVectorStore pgVectorStore) {
        var documents = createDocumentsWithMetadata();
        var titles = documents.stream()
                .map(document -> document.getMetadata().get("title"))
                .toList();
        // Delete before adding: the reader assigns new ids on each run, so repeated calls would create duplicates
        var filter = new FilterExpressionBuilder();
        pgVectorStore.delete(filter.in("title", titles).build());
        pgVectorStore.add(documents);
    }

    private List<Document> createDocumentsWithMetadata() {
        var jsonReader = new JsonReader(booksCatalog, "title", "author", "genre", "year", "description");
        List<Document> rawDocuments = jsonReader.get();
        return rawDocuments.stream()
                .map(doc -> {
                    String content = doc.getText();
                    var metadata = new HashMap<String, Object>();
                    // All examples share one vector_store table; "type" keeps books apart from the other documents
                    metadata.put("type", "book");
                    for (String line : content.split("\n")) {
                        if (line.startsWith("title: ")) {
                            metadata.put("title", line.substring(7));
                        } else if (line.startsWith("author: ")) {
                            metadata.put("author", line.substring(8));
                        } else if (line.startsWith("genre: ")) {
                            metadata.put("genre", line.substring(7));
                        } else if (line.startsWith("year: ")) {
                            try {
                                // Stored as a number, so that range filters such as year >= 2015 work
                                metadata.put("year", Integer.parseInt(line.substring(6)));
                            } catch (NumberFormatException e) {
                                metadata.put("year", line.substring(6));
                            }
                        }
                    }

                    return new Document(doc.getId(), content, metadata);
                })
                .toList();
    }

    /**
     * Runs for every HTTP connection. The name check makes sure the token is sent only to the server it belongs to.
     */
    @Bean
    public McpClientCustomizer<HttpClientStreamableHttpTransport.Builder> mcpClientCustomizer(@Value("${mcp-token}") String token) {
        return (name, builder) -> {
            if ("mcp-search".equals(name) && !token.isBlank()) {
                builder.requestBuilder(HttpRequest.newBuilder().header("Authorization", "Bearer " + token));
            }
        };
    }

    /**
     * Embeddings used by pgvector. After changing this model all documents must be ingested again,
     * because vectors produced by different models are not comparable.
     */
    @Primary
    @Bean
    public EmbeddingModel embeddingModel(OllamaEmbeddingModel embeddingModel) {
        return embeddingModel;
    }

    /**
     * Beware: the primary chat model is the small local one. Classes that need good answers inject
     * {@code OpenAiChatModel}.
     */
    @Primary
    @Bean
    public ChatModel chatModel(OllamaChatModel chatModel) {
        return chatModel;
    }

}
