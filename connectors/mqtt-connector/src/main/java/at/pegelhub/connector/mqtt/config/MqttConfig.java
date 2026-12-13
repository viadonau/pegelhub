package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConfigValidation;
import org.eclipse.paho.client.mqttv3.MqttTopic;

import java.util.List;
import java.util.Objects;

/**
 * The {@code mqtt} section of {@code connector.yaml}. The client id names the broker's persistent
 * session, so it must stay stable across restarts and be unique per connector instance.
 */
public record MqttConfig(
        MqttServer server,
        String clientId,
        List<String> topics
) {
    public MqttConfig {
        Objects.requireNonNull(server, "mqtt.server");
        clientId = ConfigValidation.requireText(clientId, "mqtt.clientId");
        topics = requireTopicFilters(topics);
    }

    private static List<String> requireTopicFilters(List<String> topics) {
        if (topics == null || topics.isEmpty()) {
            throw new IllegalArgumentException("mqtt.topics must list at least one topic filter");
        }
        for (String topic : topics) {
            ConfigValidation.requireText(topic, "mqtt.topics entry");
            MqttTopic.validate(topic, true); // true: wildcards are allowed in a topic filter
        }
        return List.copyOf(topics);
    }
}
