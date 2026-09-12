package at.pegelhub.connector.mqtt.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "mqtt.outbound")
public record MqttOutboundProperties(boolean enabled, Broker broker, String clientId, int qos,
    boolean useTls, String username, String password, int delayInterval) {
  public MqttOutboundProperties {
    if (broker == null) throw new IllegalArgumentException("outbound.broker is required");
    MqttProperties.validateClient(clientId, qos, delayInterval);
  }

  public record Broker(String host, int port) {
    public Broker {
      new MqttProperties.Broker(host, port);
    }
  }
}
