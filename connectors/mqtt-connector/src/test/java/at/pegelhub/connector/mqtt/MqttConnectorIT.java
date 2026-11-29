package at.pegelhub.connector.mqtt;

import at.pegelhub.lib.PegelHubClientFactory;
import at.pegelhub.lib.config.ConnectorConfigDirectory;
import at.pegelhub.lib.runtime.ConnectorApplication;
import at.pegelhub.lib.runtime.ConnectorRuntime;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Runs the packaged module against a disposable Mosquitto broker and a loopback Core stub. */
@Tag("integration-test")
class MqttConnectorIT {
    private static final GenericContainer<?> BROKER = new GenericContainer<>("eclipse-mosquitto:2.0.22")
            .withExposedPorts(1883)
            .withCopyToContainer(
                    Transferable.of("listener 1883\nallow_anonymous true\npersistence false\n"),
                    "/mosquitto/config/mosquitto.conf");
    private static final String CORE_SERIES = "00000000-0000-0000-0000-000000000123";
    private static final String PROBE_SERIES = "00000000-0000-0000-0000-000000000999";
    private static final String PAYLOAD = """
            {"uuid":"station-uuid","timeseries":{"uuid":"edis-series","longname":"Wasserstand",
            "shortname":"W","unit":"cm","measurement":{"timestamp":"2026-05-22T08:30:00+02:00","value":153.0}}}
            """;
    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path config;

    private final AtomicBoolean coreAvailable = new AtomicBoolean(true);
    private final AtomicInteger writeAttempts = new AtomicInteger();
    private final LinkedBlockingQueue<String> writes = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<String> probeWrites = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<String> tokenRequests = new LinkedBlockingQueue<>();
    private HttpServer core;
    private String topic;
    private MqttClient producer;
    private ConnectorRuntime connector;

    @BeforeAll
    static void startBroker() {
        BROKER.start();
    }

    @AfterAll
    static void stopBroker() {
        BROKER.stop();
    }

    @BeforeEach
    void setUp() throws Exception {
        startCoreStub();
        String clientId = "edis-in-" + UUID.randomUUID();
        topic = "edis/" + clientId;
        String coreUrl = "http://127.0.0.1:" + core.getAddress().getPort() + "/";
        Files.writeString(config.resolve("connector.yaml"), """
                core:
                  baseUrl: "%s"
                  authentication:
                    tokenUrl: "%stoken"
                    clientId: "local-mqtt-connector"
                    clientSecret: "test-secret"
                mqtt:
                  server:
                    host: "%s"
                    port: %d
                  clientId: "%s"
                  qos: 1
                  topics: ["%s"]
                """.formatted(coreUrl, coreUrl, BROKER.getHost(), BROKER.getMappedPort(1883), clientId, topic));
        Files.createDirectories(config.resolve("mappings"));
        Files.writeString(config.resolve("mappings/edis.yaml"), """
                edisTimeSeriesId: "edis-series"
                timeSeriesId: "%s"
                direction: "external-to-core"
                """.formatted(CORE_SERIES));
        Files.writeString(config.resolve("mappings/probe.yaml"), """
                edisTimeSeriesId: "probe-series"
                timeSeriesId: "%s"
                direction: "external-to-core"
                """.formatted(PROBE_SERIES));

        producer = new MqttClient("tcp://" + BROKER.getHost() + ":" + BROKER.getMappedPort(1883),
                "producer-" + UUID.randomUUID(), new MemoryPersistence());
        producer.setTimeToWait(10_000);
        producer.connect();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (connector != null) {
            connector.close();
        }
        if (producer.isConnected()) {
            producer.disconnect();
        }
        producer.close();
        core.stop(0);
    }

    @Test
    void writesEdisWaterLevelThroughTheAuthenticatedCoreClient() throws Exception {
        startConnector();

        publish(PAYLOAD);

        JsonNode write = JSON.readTree(writes.poll(10, TimeUnit.SECONDS)).path("measurements").get(0);
        assertThat(write.path("timeSeriesId").asText()).isEqualTo(CORE_SERIES);
        assertThat(write.path("observedAt").asText()).isEqualTo("2026-05-22T06:30:00Z");
        assertThat(write.path("value").asDouble()).isEqualTo(153.0);
        assertThat(tokenRequests.poll()).contains("grant_type=client_credentials", "client_id=local-mqtt-connector");
    }

    @Test
    void failedCoreWriteIsRedeliveredByTheBrokerAfterReconnect() throws Exception {
        startConnector();
        coreAvailable.set(false);

        publish(PAYLOAD);
        await().atMost(Duration.ofSeconds(10)).until(() -> writeAttempts.get() >= 1);
        assertThat(writes).isEmpty();

        coreAvailable.set(true);

        assertThat(writes.poll(15, TimeUnit.SECONDS)).isNotNull();
    }

    @Test
    void persistentSessionDeliversMessagesQueuedWhileTheConnectorWasStopped() throws Exception {
        startConnector();
        connector.close();
        connector = null;

        // Queued for the stored subscription, so delivered as live even though it is also retained.
        publish(PAYLOAD, true);
        startConnector();

        assertThat(writes.poll(15, TimeUnit.SECONDS)).isNotNull();
        assertThat(writeAttempts.get()).isEqualTo(1);
    }

    @Test
    void retainedReplaysAreSkippedOnEverySubscribe() throws Exception {
        publish(PAYLOAD, true);
        startConnector();
        assertThat(writes).isEmpty();

        // A live correction at the same timestamp must not be undone by the replay after a reconnect.
        publish(PAYLOAD.replace("153.0", "152.0"));
        assertThat(writes.poll(10, TimeUnit.SECONDS)).contains("152.0");
        connector.close();
        startConnector();
        assertThat(writes).isEmpty();
        assertThat(writeAttempts.get()).isEqualTo(1);
    }

    @Test
    void wildcardSubscriptionsDeliverTopicsWithEmptyLevels() throws Exception {
        topic = topic + "/+/level";
        rewriteTopic();
        startConnector();

        producer.publish(topic.replace("+", ""), PAYLOAD.getBytes(StandardCharsets.UTF_8), 1, false);

        assertThat(writes.poll(10, TimeUnit.SECONDS)).isNotNull();
    }

    @Test
    void unwritablePayloadsAreAcknowledgedAndDoNotBlockLaterMessages() throws Exception {
        startConnector();

        publish("{bad json}");
        publish(PAYLOAD.replace("\"uuid\":\"edis-series\",", ""));
        publish(PAYLOAD.replace("\"unit\":\"cm\"", "\"unit\":\"m\""));
        publish(PAYLOAD.replace("edis-series", "unmapped-series"));
        publish(PAYLOAD.replace("153.0", "154.0"));

        JsonNode write = JSON.readTree(writes.poll(10, TimeUnit.SECONDS)).path("measurements").get(0);
        assertThat(write.path("value").asDouble()).isEqualTo(154.0);
        assertThat(writeAttempts.get()).isEqualTo(1);
    }

    private void startConnector() throws Exception {
        connector = ConnectorApplication.start(
                new MqttConnectorModule(Duration.ofSeconds(1)), ConnectorConfigDirectory.at(config),
                PegelHubClientFactory.http());
        // The subscription is live once a probe sample on a second mapped series reaches Core.
        probeWrites.clear();
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(250)).until(() -> {
            publish(PAYLOAD.replace("edis-series", "probe-series"));
            return !probeWrites.isEmpty();
        });
        // Let extra probes drain so they cannot sit ahead of a test message in the broker queue.
        await().atMost(Duration.ofSeconds(5)).until(() -> {
            int before = probeWrites.size();
            Thread.sleep(500);
            return probeWrites.size() == before;
        });
    }

    private void publish(String payload) throws Exception {
        publish(payload, false);
    }

    private void publish(String payload, boolean retained) throws Exception {
        producer.publish(probeTopic(), payload.getBytes(StandardCharsets.UTF_8), 1, retained);
    }

    /** The concrete topic used for test and probe messages, valid for wildcard filters too. */
    private String probeTopic() {
        return topic.replace("+", "probe");
    }

    private void rewriteTopic() throws Exception {
        Path file = config.resolve("connector.yaml");
        String yaml = Files.readString(file);
        Files.writeString(file, yaml.replaceFirst("topics: \\[\"[^\"]*\"\\]", "topics: [\"" + topic + "\"]"));
    }

    private void startCoreStub() throws Exception {
        core = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        core.createContext("/token", exchange -> {
            tokenRequests.offer(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = "{\"access_token\":\"core-token\",\"expires_in\":300}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        core.createContext("/api/v1/measurements", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            boolean probe = body.contains(PROBE_SERIES);
            if (!probe) {
                writeAttempts.incrementAndGet();
            }
            boolean accepted = coreAvailable.get()
                    && "Bearer core-token".equals(exchange.getRequestHeaders().getFirst("Authorization"));
            if (accepted) {
                (probe ? probeWrites : writes).offer(body);
            }
            exchange.sendResponseHeaders(accepted ? 204 : 503, -1);
            exchange.close();
        });
        core.start();
    }
}
