package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.PegelHubClientFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Provides the shared PegelHub Core client factory. */
@Configuration
public class PegelhubClientConfig {

  @Bean
  public PegelHubClientFactory pegelHubClientFactory() {
    return PegelHubClientFactory.http();
  }
}
