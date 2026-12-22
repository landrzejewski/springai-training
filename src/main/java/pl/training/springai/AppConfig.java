package pl.training.springai;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.mcp.customizer.McpClientCustomizer;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.reader.JsonReader;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.jdbc.JdbcSessionRepository;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import pl.training.springai.exercises.advisor.PiiMaskingAdvisor;
import pl.training.springai.exercises.advisor.UsageAdvisor;

import java.net.http.HttpRequest;
import java.util.HashMap;
import java.util.List;

@Configuration
public class AppConfig {

    @Bean
    public ChatClient openAiChatClient(OpenAiChatModel openAiChatModel, SessionService sessionService) {
        //return ChatClient.create(openAiChatModel);
        return ChatClient.builder(openAiChatModel)
                .defaultAdvisors(
//                        SessionAdvisors.builder(sessionService)
//                                .memory(config -> config.eventFilter(EventFilter.lastN(10)))
//                                .build()
//                                .getFirst(),
//                        new PiiMaskingAdvisor(),
//                        new UsageAdvisor()
                )
                .build();
    }

    @Bean
    public SessionRepository sessionRepository() {
        return InMemorySessionRepository.builder().build();
    }

    @Bean
    public McpClientCustomizer<HttpClientStreamableHttpTransport.Builder> mcpClientCustomizer(@Value("${mcp-token}") String token) {
        return (name, builder) -> {
            if ("mcp-search".equalsIgnoreCase(name)) {
                builder.requestBuilder(HttpRequest.newBuilder().header("Authorization", "Bearer " + token));
            }
        };
    }

    @Value("classpath:books-catalog.json")
    private Resource booksCatalog;

    @Bean
    public SimpleVectorStore simpleVectorStore(OpenAiEmbeddingModel openAiEmbeddingModel) {
        var store = SimpleVectorStore.builder(openAiEmbeddingModel).build();
        store.add(createDocumentsWithMetadata());
        return store;
    }

    //@Autowired
    public void initPgVector(PgVectorStore pgVectorStore) {
        var documents = createDocumentsWithMetadata();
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



}
