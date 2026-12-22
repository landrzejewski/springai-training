package pl.training.springai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Starts the full context, so it needs the database, Ollama and an API key. Skipped when LOCAL_KEY is not set.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "LOCAL_KEY", matches = ".+")
class SpringaiApplicationTests {

    @Test
    void contextLoads() {
    }

}
