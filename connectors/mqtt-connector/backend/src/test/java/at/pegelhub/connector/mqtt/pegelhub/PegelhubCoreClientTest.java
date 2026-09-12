package at.pegelhub.connector.mqtt.pegelhub;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import at.pegelhub.lib.PegelHubClient;
import at.pegelhub.lib.PegelHubClientFactory;
import at.pegelhub.lib.model.Measurement;
import at.pegelhub.connector.mqtt.config.PegelhubCoreProperties;
import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PegelhubCoreClientTest {

  @Test
  void delegatesWritesToTheSharedCoreClientAndReusesIt() {
    PegelHubClient delegate = mock(PegelHubClient.class);
    PegelHubClientFactory factory = mock(PegelHubClientFactory.class);
    when(factory.create(any())).thenReturn(delegate);
    PegelhubCoreClient client = new PegelhubCoreClient(factory, runtime("secret"));
    List<Measurement> measurements = List.of(measurement());

    client.sendMeasurements(measurements);
    client.sendMeasurements(measurements);

    verify(factory, times(1)).create(any());
    verify(delegate, times(2)).sendMeasurements(measurements);
    client.close();
  }

  @Test
  void propagatesRejectedWritesSoTheMqttDeliveryCanBeRetried() {
    PegelHubClient delegate = mock(PegelHubClient.class);
    PegelHubClientFactory factory = connection -> delegate;
    org.mockito.Mockito.doThrow(new RuntimeException("rejected"))
        .when(delegate)
        .sendMeasurements(any());
    PegelhubCoreClient client = new PegelhubCoreClient(factory, runtime("secret"));

    assertThatThrownBy(() -> client.sendMeasurements(List.of(measurement())))
        .isInstanceOf(RuntimeException.class).hasMessage("rejected");
    client.close();
  }

  private static RuntimeConfig runtime(String secret) {
    RuntimeConfig runtime = new RuntimeConfig();
    runtime.setCore(
        new PegelhubCoreProperties(
            "http://localhost:8080",
            new PegelhubCoreProperties.Authentication(
                "http://localhost:8081/token", "mqtt", secret),
            Map.of("edis-series", UUID.fromString("00000000-0000-0000-0000-000000000123"))));
    return runtime;
  }

  private static Measurement measurement() {
    return new Measurement(
        UUID.fromString("00000000-0000-0000-0000-000000000123"),
        Instant.parse("2026-05-22T06:30:00Z"),
        153.0);
  }
}
