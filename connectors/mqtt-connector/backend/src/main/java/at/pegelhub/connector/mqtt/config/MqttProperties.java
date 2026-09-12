package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConfigValidation;
import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "mqtt")
public record MqttProperties(Broker broker, String clientId, int qos, boolean useTls,
    String username, String password, int delayInterval, boolean autoStart) {
  public MqttProperties {
    if (broker == null) throw new IllegalArgumentException("mqtt.broker is required");
    validateClient(clientId, qos, delayInterval);
  }

  static void validateClient(String clientId, int qos, int delay) {
    ConfigValidation.requireText(clientId, "clientId");
    if (qos < 0 || qos > 2) throw new IllegalArgumentException("qos must be between 0 and 2");
    if (delay < 1) throw new IllegalArgumentException("delayInterval must be positive");
  }

  public record Broker(String host, int port) {
    public Broker {
      ConfigValidation.requireText(host, "broker.host");
      ConfigValidation.requireTcpPort(port, "broker.port");
      try {
        if (new URI("tcp", null, host, port, null, null, null).getHost() == null) {
          throw new IllegalArgumentException("broker.host must be a hostname or IP address");
        }
      } catch (java.net.URISyntaxException exception) {
        throw new IllegalArgumentException("broker.host must be a hostname or IP address", exception);
      }
    }
  }
}
