package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConnectorConfigDirectory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MqttConnectorConfigLoaderTest {
    private static final UUID SERIES = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @TempDir
    Path tmp;

    @Test
    void loadsCheckedInExampleConfiguration() throws Exception {
        MqttConnectorConfig config = new MqttConnectorConfigLoader().load(
                ConnectorConfigDirectory.at(Path.of("examples/config")));

        assertThat(config.broker().serverUri()).isEqualTo("ssl://edis-broker.example.invalid:8883");
        assertThat(config.timeSeriesByEdisId()).containsEntry("replace-with-edis-timeseries-uuid", SERIES);
    }

    @Test
    void appliesBrokerDefaults() throws Exception {
        writeConnectorYaml("""
                  host: "127.0.0.1"
                  clientId: "edis-in"
                  topics: ["edis/#"]
                """);
        writeMapping("a.yaml", "edis-a", "external-to-core");

        MqttBrokerConfig broker = load().broker();

        assertThat(broker.serverUri()).isEqualTo("tcp://127.0.0.1:1883");
        assertThat(broker.qos()).isEqualTo(1);
        assertThat(broker.username()).isNull();
        assertThat(broker.password()).isNull();
        assertThat(broker.reconnectDelay()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void readsAllBrokerFields() throws Exception {
        writeConnectorYaml("""
                  host: "broker.local"
                  port: 18883
                  tls: true
                  clientId: "edis-in"
                  username: "user"
                  password: "secret"
                  qos: 2
                  topics: ["edis/a/#", "edis/b/+"]
                  reconnectInterval: "1m"
                """);
        writeMapping("a.yaml", "edis-a", "external-to-core");

        MqttBrokerConfig broker = load().broker();

        assertThat(broker.serverUri()).isEqualTo("ssl://broker.local:18883");
        assertThat(broker.username()).isEqualTo("user");
        assertThat(broker.password()).isEqualTo("secret");
        assertThat(broker.qos()).isEqualTo(2);
        assertThat(broker.topics()).containsExactly("edis/a/#", "edis/b/+");
        assertThat(broker.reconnectDelay()).isEqualTo(Duration.ofMinutes(1));
    }

    @Test
    void rejectsInvalidBrokerSettings() throws Exception {
        writeMapping("a.yaml", "edis-a", "external-to-core");

        for (String broker : List.of(
                "  clientId: \"edis-in\"\n  topics: [\"edis/#\"]\n",
                "  host: \"broker\"\n  topics: [\"edis/#\"]\n",
                "  host: \"broker\"\n  clientId: \"edis-in\"\n",
                "  host: \"broker\"\n  clientId: \"edis-in\"\n  topics: [\"edis/#/a\"]\n",
                "  host: \"broker\"\n  clientId: \"edis-in\"\n  topics: [\"edis/#\", \"edis/#\"]\n",
                "  host: \"broker\"\n  clientId: \"edis-in\"\n  qos: 3\n  topics: [\"edis/#\"]\n",
                "  host: \"broker\"\n  clientId: \"edis-in\"\n  port: 0\n  topics: [\"edis/#\"]\n",
                "  host: \"broker\"\n  clientId: \"edis-in\"\n  reconnectInterval: \"5\"\n  topics: [\"edis/#\"]\n",
                "  host: \"broker\"\n  clientId: \"edis-in\"\n  topic: [\"edis/#\"]\n")) {
            writeConnectorYaml(broker);
            assertThatThrownBy(this::load).as(broker).isInstanceOf(Exception.class);
        }
    }

    @Test
    void loadsMappingsAndRejectsDuplicatesAndOtherDirections() throws Exception {
        writeConnectorYaml("""
                  host: "broker"
                  clientId: "edis-in"
                  topics: ["edis/#"]
                """);
        writeMapping("a.yaml", "edis-a", "external-to-core");
        writeMapping("b.yaml", "edis-b", "external-to-core");
        assertThat(load().timeSeriesByEdisId()).containsOnlyKeys("edis-a", "edis-b");

        writeMapping("c.yaml", "edis-a", "external-to-core");
        assertThatThrownBy(this::load).hasMessageContaining("c.yaml").hasMessageContaining("edis-a");

        Files.delete(tmp.resolve("mappings/c.yaml"));
        writeMapping("c.yaml", "edis-c", "core-to-external");
        assertThatThrownBy(this::load).hasMessageContaining("core-to-external");
    }

    @Test
    void requiresAtLeastOneMapping() throws Exception {
        writeConnectorYaml("""
                  host: "broker"
                  clientId: "edis-in"
                  topics: ["edis/#"]
                """);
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

    private void writeMapping(String fileName, String edisId, String direction) throws Exception {
        Files.createDirectories(tmp.resolve("mappings"));
        Files.writeString(tmp.resolve("mappings/" + fileName), """
                edisTimeSeriesId: "%s"
                timeSeriesId: "%s"
                direction: "%s"
                """.formatted(edisId, SERIES, direction));
    }
}
