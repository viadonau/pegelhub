package at.pegelhub.connector.mqtt.mqtt;

import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import at.pegelhub.connector.mqtt.edis.EdisMessageParser;
import at.pegelhub.connector.mqtt.edis.EdisMessageProcessor;
import at.pegelhub.connector.mqtt.topic.MqttTopicRegistry;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.MqttTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Processes messages before Paho acknowledges them, so failed writes can be redelivered. */
@Slf4j
@Component
public class MqttConnection extends AbstractMqttConnection {
  private final RuntimeConfig runtime;
  private final MqttTopicRegistry topicRegistry;
  private final EdisMessageParser parser;
  private final EdisMessageProcessor processor;
  private Set<String> previousTopics = Set.of();
  private String previousSession;

  public MqttConnection(RuntimeConfig runtime, MqttTopicRegistry topicRegistry,
      EdisMessageParser parser, EdisMessageProcessor processor,
      @Value("${MQTT_DATA_DIR:./data}/inbound") String dataDirectory) {
    super(dataDirectory);
    this.runtime = runtime;
    this.topicRegistry = topicRegistry;
    this.parser = parser;
    this.processor = processor;
  }

  @Override
  public synchronized void connect() throws Exception {
    if (isConnected()) return;
    var config = runtime.mqtt();
    var client = createClient(config.broker().host(), config.broker().port(),
        config.clientId(), config.useTls());
    client.setCallback(new MqttCallback() {
      @Override
      public void connectionLost(Throwable cause) {
        log.warn("Inbound MQTT connection lost; delivery will resume after reconnect");
      }

      @Override
      public void messageArrived(String topic, MqttMessage message) {
        if (topicRegistry.allTopics().stream().noneMatch(filter -> MqttTopic.isMatched(filter, topic))) {
          return;
        }
        // Returning successfully acknowledges the delivery. Never swallow Core/relay failures here.
        parser.parse(message.getPayload()).ifPresent(processor::process);
      }

      @Override
      public void deliveryComplete(IMqttDeliveryToken token) {}
    });
    try {
      client.connect(options(config.username(), config.password()));
      String session = client.getServerURI() + "/" + config.clientId();
      Set<String> topics = topicRegistry.allTopics();
      if (session.equals(previousSession)) {
        for (String oldTopic : previousTopics) {
          if (!topics.contains(oldTopic)) client.unsubscribe(oldTopic);
        }
      }
      for (String topic : topics) client.subscribe(topic, config.qos());
      previousTopics = topics;
      previousSession = session;
      log.info("Inbound MQTT connected with {} subscription(s)", topics.size());
    } catch (Exception exception) {
      disconnect();
      throw exception;
    }
  }
}
