package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConfigValidation;
import org.eclipse.paho.client.mqttv3.MqttTopic;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * Inbound subscription. The client id identifies the broker's persistent session, so it must stay
 * stable across restarts and be unique per connector instance.
 */
public record MqttConfig(
        MqttServer server,
        String clientId,
        Integer qos,
        List<String> topics
) {
    private static final int DEFAULT_QOS = 1;

    public MqttConfig {
        Objects.requireNonNull(server, "mqtt.server");
        clientId = ConfigValidation.requireText(clientId, "mqtt.clientId");
        qos = requireSupportedQos(qos == null ? DEFAULT_QOS : qos);
        topics = validateTopics(topics);
    }

    private static int requireSupportedQos(int qos) {
        // QoS 2 would need Paho state that survives restarts; the connector runner mounts no writable volume.
        if (qos < 0 || qos > 1) {
            throw new IllegalArgumentException("mqtt.qos must be 0 or 1");
        }
        return qos;
    }

    private static List<String> validateTopics(List<String> topics) {
        if (topics == null || topics.isEmpty()) {
            throw new IllegalArgumentException("mqtt.topics must list at least one topic filter");
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String topic : topics) {
            ConfigValidation.requireText(topic, "mqtt.topics entry");
            try {
                MqttTopic.validate(topic, true);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("mqtt.topics entry is not a valid topic filter: " + topic, e);
            }
            if (!unique.add(topic)) {
                throw new IllegalArgumentException("mqtt.topics lists " + topic + " more than once");
            }
        }
        return List.copyOf(unique);
    }
}
