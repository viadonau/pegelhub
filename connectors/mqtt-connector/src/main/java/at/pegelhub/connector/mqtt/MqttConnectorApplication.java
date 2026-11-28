package at.pegelhub.connector.mqtt;

import at.pegelhub.lib.runtime.ConnectorApplication;

public final class MqttConnectorApplication {
    private MqttConnectorApplication() {
    }

    public static void main(String[] args) {
        ConnectorApplication.run(args, new MqttConnectorModule());
    }
}
