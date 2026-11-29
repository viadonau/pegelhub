package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConnectorConfigDirectory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MqttConnectorConfigLoaderTest {
    private static final UUID SERIES = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String MINIMAL_MQTT = """
              server:
                host: "broker"
                port: 1883
              clientId: "edis-in"
              topics: ["edis/#"]
            """;

    @TempDir
    Path tmp;

    @Test
    void loadsCheckedInExampleConfiguration() throws Exception {
        MqttConnectorConfig config = new MqttConnectorConfigLoader().load(
                ConnectorConfigDirectory.at(Path.of("examples/config")));

        assertThat(config.mqtt().server().serverUri()).isEqualTo("ssl://edis-broker.example.invalid:8883");
        assertThat(config.mqtt().server().authentication().username()).isEqualTo("replace-with-broker-username");
        assertThat(config.timeSeriesByEdisId()).containsEntry("replace-with-edis-timeseries-uuid", SERIES);
    }

    @Test
    void appliesDefaults() throws Exception {
        writeConnectorYaml(MINIMAL_MQTT);
        writeMapping("a.yaml", "edis-a", "external-to-core");

        MqttConfig mqtt = load().mqtt();

        assertThat(mqtt.server().serverUri()).isEqualTo("tcp://broker:1883");
        assertThat(mqtt.server().authentication()).isNull();
        assertThat(mqtt.qos()).isEqualTo(1);
    }

    @Test
    void readsAllFields() throws Exception {
        writeConnectorYaml("""
                  server:
                    host: "broker.local"
                    port: 18883
                    tls: true
                    authentication:
                      username: "user"
                      password: " secret "
                  clientId: "edis-in"
                  qos: 0
                  topics: ["edis/a/#", "edis/b/+"]
                """);
        writeMapping("a.yaml", "edis-a", "external-to-core");

        MqttConfig mqtt = load().mqtt();

        assertThat(mqtt.server().serverUri()).isEqualTo("ssl://broker.local:18883");
        assertThat(mqtt.server().authentication().username()).isEqualTo("user");
        assertThat(mqtt.server().authentication().password()).isEqualTo(" secret ");
        assertThat(mqtt.clientId()).isEqualTo("edis-in");
        assertThat(mqtt.qos()).isEqualTo(0);
        assertThat(mqtt.topics()).containsExactly("edis/a/#", "edis/b/+");
    }

    @Test
    void rejectsInvalidSettings() throws Exception {
        writeMapping("a.yaml", "edis-a", "external-to-core");
        String server = "  server:\n    host: \"broker\"\n    port: 1883\n";
        String rest = "  clientId: \"edis-in\"\n  topics: [\"edis/#\"]\n";

        for (String mqtt : List.of(
                rest,
                "  server:\n    port: 1883\n" + rest,
                "  server:\n    host: \"broker\"\n" + rest,
                "  server:\n    host: \"broker\"\n    port: 0\n" + rest,
                "  server:\n    host: \"broker\"\n    port: 1883\n    authentication:\n      username: \"u\"\n" + rest,
                server + "  topics: [\"edis/#\"]\n",
                server + "  clientId: \"edis-in\"\n",
                server + "  clientId: \"edis-in\"\n  topics: [\"edis/#/a\"]\n",
                server + "  clientId: \"edis-in\"\n  topics: [\"edis/#\", \"edis/#\"]\n",
                server + "  qos: 2\n" + rest,
                server + rest + "  reconnectInterval: \"5s\"\n")) {
            writeConnectorYaml(mqtt);
            assertThatThrownBy(this::load).as(mqtt).isInstanceOf(Exception.class);
        }
    }

    @Test
    void loadsMappingsAndRejectsDuplicatesAndOtherDirections() throws Exception {
        writeConnectorYaml(MINIMAL_MQTT);
        writeMapping("a.yaml", "edis-a", "external-to-core");
        writeMapping("b.yaml", "edis-b", "external-to-core");
        assertThat(load().timeSeriesByEdisId()).containsOnlyKeys("edis-a", "edis-b");

        writeMapping("c.yaml", "edis-a", "external-to-core");
        assertThatThrownBy(this::load).hasMessageContaining("c.yaml").hasMessageContaining("edis-a");

        writeMapping("c.yaml", "edis-c", coreSeriesOf("edis-a"), "external-to-core");
        assertThatThrownBy(this::load).hasMessageContaining("c.yaml")
                .hasMessageContaining(coreSeriesOf("edis-a").toString());

        writeMapping("c.yaml", "edis-c", "core-to-external");
        assertThatThrownBy(this::load).hasMessageContaining("core-to-external");
    }

    @Test
    void requiresAtLeastOneMapping() throws Exception {
        writeConnectorYaml(MINIMAL_MQTT);
        Files.createDirectories(tmp.resolve("mappings"));

        assertThatThrownBy(this::load).hasMessageContaining("at least one mapping");
    }

    private MqttConnectorConfig load() throws Exception {
        return new MqttConnectorConfigLoader().load(ConnectorConfigDirectory.at(tmp));
    }

    private void writeConnectorYaml(String mqttBlock) throws Exception {
        Files.writeString(tmp.resolve("connector.yaml"), """
                core:
                  baseUrl: "http://127.0.0.1:8080/"
                  authentication:
                    tokenUrl: "http://keycloak.local/token"
                    clientId: "mqtt-client"
                    clientSecret: "secret"
                mqtt:
                """ + mqttBlock);
    }

    /** Gives each EDIS series its own Core series unless a test maps it explicitly. */
    private void writeMapping(String fileName, String edisId, String direction) throws Exception {
        writeMapping(fileName, edisId, coreSeriesOf(edisId), direction);
    }

    private void writeMapping(String fileName, String edisId, UUID coreSeries, String direction)
            throws Exception {
        Files.createDirectories(tmp.resolve("mappings"));
        Files.writeString(tmp.resolve("mappings/" + fileName), """
                edisTimeSeriesId: "%s"
                timeSeriesId: "%s"
                direction: "%s"
                """.formatted(edisId, coreSeries, direction));
    }

    private static UUID coreSeriesOf(String edisId) {
        return UUID.nameUUIDFromBytes(edisId.getBytes(StandardCharsets.UTF_8));
    }
}
