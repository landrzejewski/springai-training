package pl.training.mcpserver.library;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Ćwiczenie 9, krok 8: w profilu http serwer wymaga nagłówka "Authorization: Bearer &lt;token&gt;".
 * <p>
 * Filtr servletowy wystarcza dla jednego współdzielonego tokenu klienta. Przy wielu klientach, rotacji tokenów
 * lub OAuth 2.1 (zalecanym przez specyfikację MCP dla zdalnych serwerów) lepiej użyć Spring Security
 * (oauth2-resource-server). W transporcie stdio filtra nie ma - proces serwera uruchamia sam klient,
 * więc granicą zaufania jest system operacyjny, a nie sieć.
 */
@Component
@Profile("http")
public class BearerTokenFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final byte[] expectedToken;

    public BearerTokenFilter(@Value("${library.mcp.token:}") String token) {
        // Brak skonfigurowanego tokenu = fail-closed: odrzucamy wszystkie żądania zamiast wpuszczać wszystkich
        this.expectedToken = token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        var header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (expectedToken.length == 0 || header == null || !header.startsWith(BEARER_PREFIX)
                // porównanie w stałym czasie - nie zdradza długości poprawnego prefiksu tokenu (timing attack)
                || !MessageDigest.isEqual(expectedToken, header.substring(BEARER_PREFIX.length()).getBytes(StandardCharsets.UTF_8))) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        filterChain.doFilter(request, response);
    }

}
