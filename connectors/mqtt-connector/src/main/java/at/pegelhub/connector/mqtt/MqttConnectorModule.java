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
            MqttSubscriber subscriber = runtime.own(new MqttSubscriber(config.broker(), processor::process));

            // Connects immediately, then reconnects after a lost connection or failed delivery.
            runtime.fixedDelayTask("mqtt-connection", subscriber::ensureConnected,
                    config.broker().reconnectDelay());
            return runtime.complete();
        }
    }
}
