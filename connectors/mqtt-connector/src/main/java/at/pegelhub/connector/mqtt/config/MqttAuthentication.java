package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConfigValidation;

public record MqttAuthentication(
        String username,
        String password
) {
    public MqttAuthentication {
        username = ConfigValidation.requireText(username, "mqtt.server.authentication.username");
        password = ConfigValidation.requireText(password, "mqtt.server.authentication.password");
    }
}
