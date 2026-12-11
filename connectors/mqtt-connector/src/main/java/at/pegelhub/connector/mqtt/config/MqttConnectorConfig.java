package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.CoreConnection;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/** @param pollInterval how often the received measurements are sent to Core, from {@code polling.interval} */
public record MqttConnectorConfig(
        CoreConnection coreConnection,
        MqttConfig mqtt,
        Duration pollInterval,
        Map<UUID, UUID> timeSeriesByEdisId
) {}
