package pl.training.springai;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Connects the Logback appender declared in {@code logback-spring.xml} with the OpenTelemetry instance created by
 * Spring Boot. Logback starts before the application context, so the appender cannot get it on its own. Metrics and
 * traces need no code, only the settings of the {@code observability} profile.
 */
@Configuration
@Profile("observability")
public class ObservabilityConfig {

    @Bean
    public InitializingBean openTelemetryAppenderInitializer(OpenTelemetry openTelemetry) {
        return () -> OpenTelemetryAppender.install(openTelemetry);
    }

}
