package at.pegelhub.connector.mqtt.mqtt;

import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class MqttOutboundConnection extends AbstractMqttConnection {
  private final RuntimeConfig runtime;

  public MqttOutboundConnection(RuntimeConfig runtime,
      @Value("${MQTT_DATA_DIR:./data}/outbound") String dataDirectory) {
    super(dataDirectory);
    this.runtime = runtime;
  }

  @Override
  public synchronized void connect() throws Exception {
    if (isConnected()) return;
    var config = runtime.outbound();
    var client = createClient(config.broker().host(), config.broker().port(),
        config.clientId(), config.useTls());
    try {
      client.connect(options(config.username(), config.password()));
    } catch (Exception exception) {
      disconnect();
      throw exception;
    }
  }
}
