package at.pegelhub.connector.mqtt.topic;

import at.pegelhub.connector.mqtt.config.MqttTopicsProperties;
import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Exposes the currently configured MQTT topics from the runtime holder. */
@Component
public class MqttTopicRegistry {

  private final RuntimeConfig runtime;

  /**
   * Creates the MQTT topic registry.
   *
   * @param runtime runtime configuration holder
   */
  public MqttTopicRegistry(RuntimeConfig runtime) {
    this.runtime = runtime;
  }

  /**
   * Returns the currently configured non-blank MQTT topics.
   *
   * @return the configured topics
   */
  public Set<String> allTopics() {
    MqttTopicsProperties props = runtime.topics();
    Set<String> result = new LinkedHashSet<>();
    if (props != null && props.topics() != null) {
      for (String topic : props.topics()) {
        if (topic != null && !topic.isBlank()) {
          result.add(topic);
        }
      }
    }
    return Collections.unmodifiableSet(result);
  }
}
