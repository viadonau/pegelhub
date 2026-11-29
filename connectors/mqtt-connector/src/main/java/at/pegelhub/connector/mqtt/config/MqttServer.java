package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConfigValidation;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * Broker address. With {@code tls: true} the connector connects over TLS and verifies the broker
 * hostname. Authentication is optional because brokers may allow anonymous clients.
 */
public record MqttServer(
        String host,
        int port,
        Boolean tls,
        MqttAuthentication authentication
) {
    public MqttServer {
        host = ConfigValidation.requireText(host, "mqtt.server.host").trim();
        port = ConfigValidation.requireTcpPort(port, "mqtt.server.port");
        tls = tls != null && tls;
        // Built once here so an invalid host fails at startup, not on the first connect.
        serverUri(host, port, tls);
    }

    public String serverUri() {
        return serverUri(host, port, tls);
    }

    private static String serverUri(String host, int port, boolean tls) {
        try {
            URI uri = new URI(tls ? "ssl" : "tcp", null, host, port, null, null, null);
            if (uri.getHost() == null) {
                throw new IllegalArgumentException("mqtt.server.host must be a hostname or IP address");
            }
            return uri.toString();
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("mqtt.server.host must be a hostname or IP address", e);
        }
    }
}
