package pl.training.springai.exercises.mcp;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import org.springframework.ai.mcp.customizer.McpClientCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.http.HttpRequest;
import java.util.Set;

/**
 * Adds the bearer token to selected connections only, so it is never sent to other MCP servers.
 */
@Configuration
public class McpLibraryClientConfig {

    @Bean
    public McpClientCustomizer<HttpClientStreamableHttpTransport.Builder> libraryMcpClientCustomizer(
            @Value("${mcp-library.authorized-connections:library}") Set<String> authorizedConnections,
            @Value("${mcp-library.token:}") String token) {
        return (name, builder) -> {
            if (authorizedConnections.contains(name) && !token.isBlank()) {
                builder.requestBuilder(HttpRequest.newBuilder().header("Authorization", "Bearer " + token));
            }
        };
    }

}
