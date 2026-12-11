package at.pegelhub.connector.mqtt;

import at.pegelhub.connector.mqtt.config.MqttConnectorConfig;
import at.pegelhub.connector.mqtt.config.MqttConnectorConfigLoader;
import at.pegelhub.connector.mqtt.edis.EdisMessageParser;
import at.pegelhub.connector.mqtt.mqtt.MqttSubscriber;
import at.pegelhub.lib.PegelHubClient;
import at.pegelhub.lib.PegelHubClientFactory;
import at.pegelhub.lib.config.ConnectorConfigDirectory;
import at.pegelhub.lib.runtime.ConnectorModule;
import at.pegelhub.lib.runtime.ConnectorRuntimeAssembly;
import at.pegelhub.lib.runtime.ConnectorRuntimeDefinition;

import java.time.Duration;

/**
 * Subscribes to EDIS messages and writes their water levels to Core.
 *
 * <p>The MQTT callback only parses a message and queues its measurement, which acknowledges the message.
 * A separate job writes the queue to Core, so a slow or refusing Core never blocks the broker connection.
 * On shutdown the job writes the queue once more, after the subscriber has disconnected.
 */
public final class MqttConnectorModule implements ConnectorModule {
    private final MqttConnectorConfigLoader configLoader = new MqttConnectorConfigLoader();

    @Override
    public String name() {
        return "MQTT Connector";
    }

    @Override
    public ConnectorRuntimeDefinition define(
            ConnectorConfigDirectory configDirectory,
            PegelHubClientFactory coreClients) throws Exception {
        MqttConnectorConfig config = configLoader.load(configDirectory);
        EdisMessageParser parser = new EdisMessageParser(config.timeSeriesByEdisId());

        try (ConnectorRuntimeAssembly runtime = ConnectorRuntimeAssembly.begin(name())) {
            // The runtime closes what it owns in reverse order: the subscriber disconnects, then the job
            // sends what is still queued, then the Core client closes.
            PegelHubClient client = runtime.own(coreClients.create(config.coreConnection()));
            MqttToCoreJob mqttToCore = runtime.own(new MqttToCoreJob(client));
            MqttSubscriber subscriber = runtime.own(new MqttSubscriber(
                    config.mqtt(), payload -> parser.parse(payload).ifPresent(mqttToCore::add)));

            runtime
                    .threadCount(2) // a slow broker connect must not delay Core writes, nor the reverse
                    .fixedDelayTask("mqtt-reconnect", subscriber::ensureConnected, Duration.ofSeconds(10))
                    .fixedDelayTask("mqtt-to-core", mqttToCore, Duration.ofSeconds(1), config.pollInterval());
            return runtime.complete();
        }
    }
}
