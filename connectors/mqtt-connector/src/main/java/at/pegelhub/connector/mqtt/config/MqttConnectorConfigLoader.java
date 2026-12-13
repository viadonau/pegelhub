package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConnectorConfigDirectory;
import at.pegelhub.lib.config.ConnectorMappingLoader;
import at.pegelhub.lib.config.CoreConnection;
import at.pegelhub.lib.config.LoadedMapping;
import at.pegelhub.lib.config.MappingDirection;
import at.pegelhub.lib.config.MappingFilesConfig;
import at.pegelhub.lib.config.PollingConfig;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class MqttConnectorConfigLoader {
    private static final String CONNECTOR_NAME = "MQTT Connector";

    public MqttConnectorConfig load(ConnectorConfigDirectory configDirectory) throws IOException {
        MqttConfigFile configFile = configDirectory.readYaml("connector.yaml", MqttConfigFile.class);
        Duration pollInterval = configFile.polling().duration();
        List<LoadedMapping<EdisMapping>> loadedMappings = ConnectorMappingLoader.loadRequired(
                configDirectory,
                CONNECTOR_NAME,
                MappingFilesConfig.directoryOf(configFile.mappings()),
                EdisMapping.class);
        ConnectorMappingLoader.requireDirections(
                CONNECTOR_NAME,
                loadedMappings,
                MappingDirection.EXTERNAL_TO_CORE);

        return new MqttConnectorConfig(
                configFile.core(), configFile.mqtt(), pollInterval, indexByEdisId(loadedMappings));
    }

    /**
     * Maps EDIS and Core time series one to one. A second EDIS series for the same Core series would
     * overwrite the first one's values at the same timestamp.
     */
    private static Map<UUID, UUID> indexByEdisId(List<LoadedMapping<EdisMapping>> loadedMappings) {
        Map<UUID, UUID> timeSeriesByEdisId = new HashMap<>();
        Set<UUID> mappedTimeSeries = new HashSet<>();
        for (LoadedMapping<EdisMapping> loaded : loadedMappings) {
            EdisMapping mapping = loaded.value();
            if (timeSeriesByEdisId.putIfAbsent(mapping.edisTimeSeriesId(), mapping.timeSeriesId()) != null) {
                throw invalid(loaded, "duplicates EDIS time series " + mapping.edisTimeSeriesId());
            }
            if (!mappedTimeSeries.add(mapping.timeSeriesId())) {
                throw invalid(loaded, "duplicates Core time series " + mapping.timeSeriesId());
            }
        }
        return timeSeriesByEdisId;
    }

    private static IllegalArgumentException invalid(LoadedMapping<EdisMapping> mapping, String message) {
        return new IllegalArgumentException(CONNECTOR_NAME + " mapping " + mapping.fileName() + " " + message);
    }

    private record MqttConfigFile(
            CoreConnection core,
            PollingConfig polling,
            MqttConfig mqtt,
            MappingFilesConfig mappings
    ) {
        private MqttConfigFile {
            Objects.requireNonNull(core, "core");
            Objects.requireNonNull(polling, "polling");
            Objects.requireNonNull(mqtt, "mqtt");
        }
    }
}
