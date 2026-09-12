package at.pegelhub.connector.mqtt.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides Jackson configuration for the application.
 *
 * <p>Registers Jackson modules required for serialization and deserialization of Java date and time
 * types such as {@link java.time.OffsetDateTime}. The configured {@link
 * com.fasterxml.jackson.databind.ObjectMapper} is used throughout the application, including EDIS
 * MQTT message parsing.
 */
@Configuration
public class JacksonConfig {

  @Bean
  public ObjectMapper objectMapper() {
    return new ObjectMapper().registerModule(new JavaTimeModule()).findAndRegisterModules();
  }
}
