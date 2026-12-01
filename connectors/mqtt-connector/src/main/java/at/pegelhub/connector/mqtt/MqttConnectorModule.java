package at.pegelhub.connector.mqtt;

import at.pegelhub.connector.mqtt.config.MqttConnectorConfig;
import at.pegelhub.connector.mqtt.config.MqttConnectorConfigLoader;
import at.pegelhub.connector.mqtt.edis.EdisMessageProcessor;
import at.pegelhub.connector.mqtt.mqtt.MqttSubscriber;
import at.pegelhub.lib.PegelHubClient;
import at.pegelhub.lib.PegelHubClientFactory;
import at.pegelhub.lib.config.ConnectorConfigDirectory;
import at.pegelhub.lib.runtime.ConnectorModule;
import at.pegelhub.lib.runtime.ConnectorRuntimeAssembly;
import at.pegelhub.lib.runtime.ConnectorRuntimeDefinition;

import java.time.Duration;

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

        try (ConnectorRuntimeAssembly runtime = ConnectorRuntimeAssembly.begin(name())) {
            PegelHubClient client = runtime.own(coreClients.create(config.coreConnection()));
            EdisMessageProcessor processor = new EdisMessageProcessor(config.timeSeriesByEdisId(), client);
            MqttSubscriber subscriber = runtime.own(new MqttSubscriber(config.mqtt(), processor::process));

            // Connects at startup and reconnects after a lost connection or a failed Core write.
            runtime.fixedDelayTask("mqtt-reconnect", subscriber::ensureConnected, Duration.ofSeconds(10));
            return runtime.complete();
        }
    }
}
