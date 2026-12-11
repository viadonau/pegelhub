package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConnectorConfigDirectory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class MqttConnectorConfigLoaderTest {
    private static final String POLLING = """
            polling:
              interval: "10s"
            """;
    private static final UUID EDIS_A = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID EDIS_B = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    /** The smallest valid {@code mqtt} section. */
    private static final String MQTT = """
              server:
                host: "broker"
                port: 1883
                tls: false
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
        assertThat(config.pollInterval()).isEqualTo(Duration.ofSeconds(10));
        assertThat(config.mqtt().server().authentication().username()).isEqualTo("replace-with-broker-username");
        assertThat(config.timeSeriesByEdisId()).containsEntry(
                UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"),
                UUID.fromString("11111111-1111-1111-1111-111111111111"));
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
                  topics: ["edis/a/#", "edis/b/+"]
                """);
        writeMapping("a.yaml", EDIS_A, "external-to-core");

        MqttConfig mqtt = load().mqtt();

        assertThat(mqtt.server().serverUri()).isEqualTo("ssl://broker.local:18883");
        assertThat(mqtt.server().authentication().username()).isEqualTo("user");
        assertThat(mqtt.server().authentication().password()).isEqualTo(" secret ");
        assertThat(mqtt.clientId()).isEqualTo("edis-in");
        assertThat(mqtt.topics()).containsExactly("edis/a/#", "edis/b/+");
    }

    @Test
    void authenticationIsOptional() throws Exception {
        writeConnectorYaml(MQTT);
        writeMapping("a.yaml", EDIS_A, "external-to-core");

        MqttServer server = load().mqtt().server();

        assertThat(server.serverUri()).isEqualTo("tcp://broker:1883");
        assertThat(server.authentication()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSettings")
    void rejectsInvalidSettings(String problem, String mqtt, String expectedMessage) throws Exception {
        writeConnectorYaml(mqtt);
        writeMapping("a.yaml", EDIS_A, "external-to-core");

        assertThatThrownBy(this::load).hasMessageContaining(expectedMessage);
    }

    private static Stream<Arguments> invalidSettings() {
        return Stream.of(
                arguments("no server", "  clientId: \"edis-in\"\n  topics: [\"edis/#\"]\n", "mqtt.server"),
                arguments("no host", MQTT.replace("    host: \"broker\"\n", ""), "mqtt.server.host"),
                arguments("no port", MQTT.replace("    port: 1883\n", ""), "mqtt.server.port"),
                arguments("port out of range", MQTT.replace("1883", "0"), "mqtt.server.port"),
                arguments("no tls", MQTT.replace("    tls: false\n", ""), "mqtt.server.tls"),
                arguments("no password", MQTT.replace("    tls: false\n",
                        "    tls: false\n    authentication:\n      username: \"user\"\n"),
                        "mqtt.server.authentication.password"),
                arguments("no clientId", MQTT.replace("  clientId: \"edis-in\"\n", ""), "mqtt.clientId"),
                arguments("no topics", MQTT.replace("  topics: [\"edis/#\"]\n", ""), "mqtt.topics"),
                arguments("invalid topic filter", MQTT.replace("edis/#", "edis/#/a"), "edis/#/a"),
                arguments("unknown key", MQTT + "  qos: 1\n", "qos"));
    }

    @Test
    void readsThePollingInterval() throws Exception {
        writeConfigFile(POLLING.replace("10s", "2m"), MQTT);
        writeMapping("a.yaml", EDIS_A, "external-to-core");

        assertThat(load().pollInterval()).isEqualTo(Duration.ofMinutes(2));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidPolling")
    void rejectsAMissingOrInvalidPollingInterval(String problem, String polling) throws Exception {
        writeConfigFile(polling, MQTT);
        writeMapping("a.yaml", EDIS_A, "external-to-core");

        assertThatThrownBy(this::load).hasMessageContaining("polling");
    }

    private static Stream<Arguments> invalidPolling() {
        return Stream.of(
                arguments("no polling section", ""),
                arguments("no interval", "polling: {}\n"),
                arguments("no unit", POLLING.replace("10s", "10")),
                arguments("zero", POLLING.replace("10s", "0s")));
    }

    @Test
    void mapsEachEdisSeriesToItsCoreSeries() throws Exception {
        writeConnectorYaml(MQTT);
        writeMapping("a.yaml", EDIS_A, "external-to-core");
        writeMapping("b.yaml", EDIS_B, "external-to-core");

        assertThat(load().timeSeriesByEdisId()).containsOnly(
                entry(EDIS_A, coreSeriesOf(EDIS_A)),
                entry(EDIS_B, coreSeriesOf(EDIS_B)));
    }

    @Test
    void rejectsAnEdisIdThatIsNotAUuid() throws Exception {
        writeConnectorYaml(MQTT);
        writeMapping("a.yaml", "edis-a", coreSeriesOf(EDIS_A), "external-to-core");

        assertThatThrownBy(this::load).hasMessageContaining("a.yaml").hasMessageContaining("edis-a");
    }

    @Test
    void rejectsTwoMappingsOfTheSameEdisSeries() throws Exception {
        writeConnectorYaml(MQTT);
        writeMapping("a.yaml", EDIS_A, "external-to-core");
        // Matching ignores case, so the same id in upper case is a duplicate.
        writeMapping("b.yaml", EDIS_A.toString().toUpperCase(), coreSeriesOf(EDIS_B), "external-to-core");

        assertThatThrownBy(this::load).hasMessageContaining("b.yaml").hasMessageContaining(EDIS_A.toString());
    }

    @Test
    void rejectsTwoMappingsToTheSameCoreSeries() throws Exception {
        writeConnectorYaml(MQTT);
        writeMapping("a.yaml", EDIS_A, "external-to-core");
        writeMapping("b.yaml", EDIS_B.toString(), coreSeriesOf(EDIS_A), "external-to-core");

        assertThatThrownBy(this::load)
                .hasMessageContaining("b.yaml")
                .hasMessageContaining(coreSeriesOf(EDIS_A).toString());
    }

    @Test
    void rejectsCoreToExternalMappings() throws Exception {
        writeConnectorYaml(MQTT);
        writeMapping("a.yaml", EDIS_A, "core-to-external");

        assertThatThrownBy(this::load).hasMessageContaining("core-to-external");
    }

    @Test
    void requiresAtLeastOneMapping() throws Exception {
        writeConnectorYaml(MQTT);
        Files.createDirectories(tmp.resolve("mappings"));

        assertThatThrownBy(this::load).hasMessageContaining("at least one mapping");
    }

    private MqttConnectorConfig load() throws Exception {
        return new MqttConnectorConfigLoader().load(ConnectorConfigDirectory.at(tmp));
    }

    private void writeConnectorYaml(String mqttSection) throws Exception {
        writeConfigFile(POLLING, mqttSection);
    }

    private void writeConfigFile(String pollingSection, String mqttSection) throws Exception {
        Files.writeString(tmp.resolve("connector.yaml"), """
                core:
                  baseUrl: "http://127.0.0.1:8080/"
                  authentication:
                    tokenUrl: "http://keycloak.local/token"
                    clientId: "mqtt-client"
                    clientSecret: "secret"
                """ + pollingSection + "mqtt:\n" + mqttSection);
    }

    private void writeMapping(String fileName, UUID edisId, String direction) throws Exception {
        writeMapping(fileName, edisId.toString(), coreSeriesOf(edisId), direction);
    }

    private void writeMapping(String fileName, String edisId, UUID coreSeries, String direction) throws Exception {
        Files.createDirectories(tmp.resolve("mappings"));
        Files.writeString(tmp.resolve("mappings/" + fileName), """
                edisTimeSeriesId: "%s"
                timeSeriesId: "%s"
                direction: "%s"
                """.formatted(edisId, coreSeries, direction));
    }

    /** A fixed Core series per EDIS series, so mappings only collide when a test makes them. */
    private static UUID coreSeriesOf(UUID edisId) {
        return UUID.nameUUIDFromBytes(edisId.toString().getBytes(StandardCharsets.UTF_8));
    }
}
