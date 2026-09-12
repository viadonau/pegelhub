package at.pegelhub.connector.mqtt.pegelhub;

import at.pegelhub.lib.PegelHubClient;
import at.pegelhub.lib.PegelHubClientFactory;
import at.pegelhub.lib.config.CoreConnection;
import at.pegelhub.lib.model.Measurement;
import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import jakarta.annotation.PreDestroy;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Client for forwarding measurements to Pegelhub Core API. */
@Slf4j
@Component
public class PegelhubCoreClient {

  private final PegelHubClientFactory clientFactory;
  private final RuntimeConfig runtime;
  private CoreConnection activeConnection;
  private PegelHubClient client;

  /**
   * Creates the Pegelhub Core client.
   *
   * @param clientFactory shared PegelHub client factory
   * @param runtime runtime configuration holder
   */
  public PegelhubCoreClient(PegelHubClientFactory clientFactory, RuntimeConfig runtime) {
    this.clientFactory = clientFactory;
    this.runtime = runtime;
  }

  /**
   * Sends measurements to Pegelhub Core.
   *
   * @param measurements measurements to write
   */
  public synchronized void sendMeasurements(List<Measurement> measurements) {
    currentClient().sendMeasurements(measurements);
    log.debug("Forwarded {} measurement(s) to Pegelhub Core", measurements.size());
  }

  private PegelHubClient currentClient() {
    CoreConnection configuredConnection = runtime.core().connection();
    if (client == null || !configuredConnection.equals(activeConnection)) {
      close();
      activeConnection = configuredConnection;
      client = clientFactory.create(configuredConnection);
    }
    return client;
  }

  /** Closes the current HTTP client. */
  @PreDestroy
  public synchronized void close() {
    if (client == null) {
      return;
    }
    try {
      client.close();
    } catch (Exception exception) {
      log.warn("Failed to close PegelHub Core client", exception);
    } finally {
      client = null;
      activeConnection = null;
    }
  }
}
