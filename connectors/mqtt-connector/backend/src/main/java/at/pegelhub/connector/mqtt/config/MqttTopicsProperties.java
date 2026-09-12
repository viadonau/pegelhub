package at.pegelhub.connector.mqtt.config;

import java.util.List;
import org.eclipse.paho.client.mqttv3.MqttTopic;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "mqtt-topics")
public record MqttTopicsProperties(List<String> topics) {
  public MqttTopicsProperties {
    if (topics == null || topics.isEmpty()) throw new IllegalArgumentException("topics must not be empty");
    for (String topic : topics) {
      if (topic == null || topic.isBlank()) throw new IllegalArgumentException("topics must not be blank");
      MqttTopic.validate(topic, true);
    }
    topics = List.copyOf(topics);
  }
}
