package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConnectorConfigDirectory;
import at.pegelhub.lib.config.ConnectorMappingLoader;
import at.pegelhub.lib.config.CoreConnection;
import at.pegelhub.lib.config.LoadedMapping;
import at.pegelhub.lib.config.MappingDirection;
import at.pegelhub.lib.config.MappingFilesConfig;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class MqttConnectorConfigLoader {
    private static final String CONNECTOR_NAME = "MQTT Connector";

    public MqttConnectorConfig load(ConnectorConfigDirectory configDirectory) throws IOException {
        MqttConfigFile configFile = configDirectory.readYaml("connector.yaml", MqttConfigFile.class);
        List<LoadedMapping<EdisMapping>> loadedMappings = ConnectorMappingLoader.loadRequired(
                configDirectory,
                CONNECTOR_NAME,
                MappingFilesConfig.directoryOf(configFile.mappings()),
                EdisMapping.class);
        ConnectorMappingLoader.requireDirections(
                CONNECTOR_NAME,
                loadedMappings,
                MappingDirection.EXTERNAL_TO_CORE);

        return new MqttConnectorConfig(configFile.core(), configFile.mqtt(), indexByEdisId(loadedMappings));
    }

    /** Each EDIS time series may be mapped once, so a reading never fans out to several Core series. */
    private static Map<String, UUID> indexByEdisId(List<LoadedMapping<EdisMapping>> loadedMappings) {
        Map<String, UUID> timeSeriesByEdisId = new LinkedHashMap<>();
        for (LoadedMapping<EdisMapping> loaded : loadedMappings) {
            EdisMapping mapping = loaded.value();
            if (timeSeriesByEdisId.putIfAbsent(mapping.edisTimeSeriesId(), mapping.timeSeriesId()) != null) {
                throw new IllegalArgumentException(CONNECTOR_NAME + " mapping " + loaded.fileName()
                        + " repeats EDIS time series " + mapping.edisTimeSeriesId());
            }
        }
        return timeSeriesByEdisId;
    }

    private record MqttConfigFile(
            CoreConnection core,
            MqttBrokerConfig mqtt,
            MappingFilesConfig mappings
    ) {
        private MqttConfigFile {
            Objects.requireNonNull(core, "core");
            Objects.requireNonNull(mqtt, "mqtt");
        }
    }
}
