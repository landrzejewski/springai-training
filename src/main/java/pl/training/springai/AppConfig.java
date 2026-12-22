package pl.training.springai;


import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.mcp.customizer.McpClientCustomizer;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.reader.JsonReader;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.Resource;
import pl.training.springai.exercises.advisor.PiiMaskingAdvisor;
import pl.training.springai.exercises.advisor.UsageAdvisor;

import java.net.http.HttpRequest;
import java.util.HashMap;
import java.util.List;

@Configuration
public class AppConfig {

    public static final String DEFAULT_SESSION_ID = "default";

    @Bean
    public ChatClient openAiChatClient(OpenAiChatModel chatModel, SessionService sessionService) {
        //return ChatClient.create(chatModel);
        return ChatClient.builder(chatModel)
                //.defaultTools()
                .defaultAdvisors(advisorSpec -> advisorSpec
//                        .advisors(SessionAdvisors.builder(sessionService)
//                                .memory(memory -> memory.eventFilter(EventFilter.lastN(10)))
//                                .build())
                        // Ćwiczenie 2: kolejność wynika z getOrder(), a nie z kolejności rejestracji
                        .advisors(new PiiMaskingAdvisor(), new UsageAdvisor())
                        // SessionMemoryAdvisor requires a session id on every request
//                        .param(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY, DEFAULT_SESSION_ID)
                )
                .build();
    }

    // SessionRepository (JdbcSessionRepository) and SessionService are auto-configured
    // by spring-ai-starter-model-session-jdbc. In-memory alternative:
    //
    // @Bean
    // public SessionRepository sessionRepository() {
    //     return InMemorySessionRepository.builder().build();
    // }

    @Value("classpath:books-catalog.json")
    private Resource booksCatalog;

    @Bean
    public SimpleVectorStore simpleVectorStore(OpenAiEmbeddingModel embeddingModel) {
        var store = SimpleVectorStore.builder(embeddingModel).build();
        var documents = createDocumentsWithMetadata();
        store.add(documents);
        return store;
    }

    public static final String BOOK_TYPE_FILTER = "type == 'book'";

    /*
     Ćwiczenie 6: ponowne wywołanie /init-pgvector nie dubluje książek. Usuwamy wcześniej zapisane wiersze
     po tytułach (obejmuje to też wiersze zapisane przed dodaniem metadanej "type"), a potem dodajemy katalog od nowa.
     */
    public void initPgVector(PgVectorStore pgVectorStore) {
        var documents = createDocumentsWithMetadata();
        var titles = documents.stream()
                .map(document -> document.getMetadata().get("title"))
                .toList();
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
                    // Ćwiczenie 6: wyróżnik książek - w tej samej tabeli vector_store leży też baza wiedzy sklepu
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

    @Bean
    public McpClientCustomizer<HttpClientStreamableHttpTransport.Builder> mcpClientCustomizer(@Value("${mcp-token}") String token) {
        return (name, builder) -> {
            if ("mcp-search".equals(name)) {
                builder.requestBuilder(HttpRequest.newBuilder().header("Authorization", "Bearer " + token));
            }
        };
    }

    @Primary
    @Bean
    public EmbeddingModel embeddingModel(OllamaEmbeddingModel embeddingModel) {
        return embeddingModel;
    }

    @Primary
    @Bean
    public ChatModel chatModel(OllamaChatModel chatModel) {
        return chatModel;
    }

}
