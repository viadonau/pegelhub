package at.pegelhub.connector.mqtt.mqtt;

import java.net.URI;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MqttDefaultFilePersistence;

/** Shared broker lifecycle; persistent sessions keep unacknowledged deliveries at the broker. */
@Slf4j
public abstract class AbstractMqttConnection {

  protected volatile MqttClient mqttClient;
  private final String dataDirectory;

  protected AbstractMqttConnection(String dataDirectory) {
    this.dataDirectory = dataDirectory;
  }

  public abstract void connect() throws Exception;

  protected MqttClient createClient(String host, int port, String clientId, boolean tls)
      throws Exception {
    disconnect();
    String uri = new URI(tls ? "ssl" : "tcp", null, host, port, null, null, null).toString();
    MqttClient client = new MqttClient(uri, clientId, new MqttDefaultFilePersistence(dataDirectory));
    client.setTimeToWait(30_000);
    mqttClient = client;
    return client;
  }

  protected MqttConnectOptions options(String username, String password) {
    MqttConnectOptions options = new MqttConnectOptions();
    options.setCleanSession(false);
    options.setAutomaticReconnect(false); // The lifecycle task also retries initial connection failures.
    options.setConnectionTimeout(10);
    options.setKeepAliveInterval(30);
    options.setHttpsHostnameVerificationEnabled(true);
    if (username != null && !username.isBlank()) {
      options.setUserName(username);
    }
    if (password != null && !password.isEmpty()) {
      options.setPassword(password.toCharArray());
    }
    return options;
  }

  public synchronized void disconnect() {
    MqttClient client = mqttClient;
    mqttClient = null;
    if (client == null) return;
    try {
      if (client.isConnected()) client.disconnect(1_000);
    } catch (Exception exception) {
      log.warn("MQTT disconnect failed; closing client", exception);
    } finally {
      try {
        client.close(true);
      } catch (Exception exception) {
        log.warn("MQTT client close failed", exception);
      }
    }
  }

  public boolean isConnected() {
    MqttClient client = mqttClient;
    return client != null && client.isConnected();
  }

  public synchronized void publishMessage(String topic, byte[] payload, int qos, boolean retained) {
    if (!isConnected()) throw new IllegalStateException("Outbound MQTT broker is unavailable");
    try {
      mqttClient.publish(topic, payload, qos, retained);
    } catch (Exception exception) {
      throw new IllegalStateException("Outbound MQTT publish failed", exception);
    }
  }
}
