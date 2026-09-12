package at.pegelhub.connector.mqtt.config;

import at.pegelhub.connector.mqtt.mqtt.MqttConnection;
import at.pegelhub.connector.mqtt.mqtt.MqttOutboundConnection;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("mqtt")
@RequiredArgsConstructor
public class MqttHealthIndicator implements HealthIndicator {
  private final RuntimeConfig runtime;
  private final MqttConnection inbound;
  private final MqttOutboundConnection outbound;

  @Override
  public Health health() {
    if (!runtime.mqtt().autoStart()) return Health.up().withDetail("state", "disabled").build();
    boolean ready = inbound.isConnected() && (!runtime.outbound().enabled() || outbound.isConnected());
    return ready ? Health.up().build() : Health.outOfService().build();
  }
}
