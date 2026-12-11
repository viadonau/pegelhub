package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConfigValidation;

import java.net.URI;
import java.util.Objects;

/**
 * Broker address. With {@code tls: true} the connection uses TLS and verifies the broker hostname.
 * Authentication may be omitted for brokers that accept anonymous clients.
 */
public record MqttServer(
        String host,
        int port,
        Boolean tls,
        MqttAuthentication authentication
) {
    public MqttServer {
        host = ConfigValidation.requireText(host, "mqtt.server.host");
        port = ConfigValidation.requireTcpPort(port, "mqtt.server.port");
        // A Boolean, so a missing setting fails instead of defaulting to an unencrypted connection.
        Objects.requireNonNull(tls, "mqtt.server.tls");
    }

    /** Paho's broker address: {@code ssl://} connects with TLS, {@code tcp://} without. */
    public String serverUri() {
        URI uri = URI.create((tls ? "ssl" : "tcp") + "://" + host + ":" + port);
        // Such a host, e.g. "my_broker", passes Paho's own checks and fails only when it connects.
        if (uri.getHost() == null) {
            throw new IllegalArgumentException("mqtt.server.host is not a valid hostname: " + host);
        }
        return uri.toString();
    }
}
