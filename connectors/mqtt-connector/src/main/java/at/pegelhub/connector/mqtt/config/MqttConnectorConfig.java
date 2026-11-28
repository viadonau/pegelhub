package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.CoreConnection;

import java.util.Map;
import java.util.UUID;

public record MqttConnectorConfig(
        CoreConnection coreConnection,
        MqttBrokerConfig broker,
        Map<String, UUID> timeSeriesByEdisId
) {
    public MqttConnectorConfig {
        timeSeriesByEdisId = Map.copyOf(timeSeriesByEdisId);
    }
}
