package pl.training.springai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

// kontekst łączy się z modelem i bazą (embeddingi katalogu przy starcie), więc bez klucza API test jest pomijany
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "API_KEY", matches = ".+")
class SpringaiApplicationTests {

    @Test
    void contextLoads() {
    }

}
