package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConfigValidation;
import at.pegelhub.lib.config.PollingConfig;
import org.eclipse.paho.client.mqttv3.MqttTopic;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Inbound broker connection. The client id identifies the broker's persistent session, so it must
 * stay stable across restarts and be unique per connector instance.
 */
public record MqttBrokerConfig(
        String host,
        Integer port,
        Boolean tls,
        String clientId,
        String username,
        String password,
        Integer qos,
        List<String> topics,
        String reconnectInterval
) {
    private static final String DEFAULT_RECONNECT_INTERVAL = "10s";
    private static final int DEFAULT_QOS = 1;

    public MqttBrokerConfig {
        host = ConfigValidation.requireText(host, "mqtt.host").trim();
        tls = tls != null && tls;
        port = ConfigValidation.requireTcpPort(port == null ? defaultPort(tls) : port, "mqtt.port");
        clientId = ConfigValidation.requireText(clientId, "mqtt.clientId");
        username = username == null || username.isBlank() ? null : username;
        // Unlike the username, a password is kept as written: whitespace can be part of it.
        password = password == null || password.isEmpty() ? null : password;
        qos = requireSupportedQos(qos == null ? DEFAULT_QOS : qos);
        topics = validateTopics(topics);
        reconnectInterval = reconnectInterval == null || reconnectInterval.isBlank()
                ? DEFAULT_RECONNECT_INTERVAL
                : reconnectInterval.trim();

        // Derived values are built once here so an invalid config fails at startup, not on first use.
        parseDelay(reconnectInterval);
        serverUri(host, port, tls);
    }

    public String serverUri() {
        return serverUri(host, port, tls);
    }

    public Duration reconnectDelay() {
        return parseDelay(reconnectInterval);
    }

    private static int defaultPort(boolean tls) {
        return tls ? 8883 : 1883;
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

    private static Duration parseDelay(String interval) {
        try {
            return new PollingConfig(interval).duration();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "mqtt.reconnectInterval must be a positive number followed by s, m, or h", e);
        }
    }

    private static String serverUri(String host, int port, boolean tls) {
        try {
            URI uri = new URI(tls ? "ssl" : "tcp", null, host, port, null, null, null);
            if (uri.getHost() == null) {
                throw new IllegalArgumentException("mqtt.host must be a hostname or IP address");
            }
            return uri.toString();
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("mqtt.host must be a hostname or IP address", e);
        }
    }
}
