package at.pegelhub.connector.mqtt;

import at.pegelhub.connector.mqtt.mqtt.MqttSubscriber;
import at.pegelhub.lib.PegelHubClientFactory;
import at.pegelhub.lib.config.ConnectorConfigDirectory;
import at.pegelhub.lib.runtime.ConnectorApplication;
import at.pegelhub.lib.runtime.ConnectorRuntime;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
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
import org.slf4j.LoggerFactory;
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

/** Runs the connector against a disposable Mosquitto broker and a loopback stub of Core and Keycloak. */
@Tag("integration-test")
class MqttConnectorIT {
    private static final GenericContainer<?> BROKER = new GenericContainer<>("eclipse-mosquitto:2.0.22")
            .withExposedPorts(1883)
            .withCopyToContainer(
                    Transferable.of("listener 1883\nallow_anonymous true\npersistence false\n"),
                    "/mosquitto/config/mosquitto.conf");
    private static final String CORE_SERIES = "00000000-0000-0000-0000-000000000123";
    /** A series the Core stub refuses, like one that was deactivated in Core. */
    private static final String REFUSED_SERIES = "00000000-0000-0000-0000-000000000403";
    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path config;

    private final AtomicBoolean coreAvailable = new AtomicBoolean(true);
    private final AtomicInteger writeAttempts = new AtomicInteger();
    private final AtomicInteger refusedAttempts = new AtomicInteger();
    private final LinkedBlockingQueue<String> acceptedWrites = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<String> tokenRequests = new LinkedBlockingQueue<>();
    private final AtomicInteger brokerConnects = new AtomicInteger();
    private final AppenderBase<ILoggingEvent> connectCounter = new AppenderBase<>() {
        @Override
        protected void append(ILoggingEvent event) {
            if (event.getFormattedMessage().startsWith("Connected to MQTT broker")) {
                brokerConnects.incrementAndGet();
            }
        }
    };
    private HttpServer core;
    private MqttClient publisher;
    private String topic;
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
        connectCounter.start();
        subscriberLog().addAppender(connectCounter);
        startCoreStub();
        String clientId = "edis-in-" + UUID.randomUUID();
        topic = "edis/" + clientId;
        writeConfig(clientId);

        publisher = new MqttClient(brokerUri(), "publisher-" + UUID.randomUUID(), new MemoryPersistence());
        publisher.setTimeToWait(10_000);
        publisher.connect();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (connector != null) {
            connector.close();
        }
        publisher.disconnect();
        publisher.close();
        core.stop(0);
        subscriberLog().detachAppender(connectCounter);
    }

    @Test
    void writesEdisWaterLevelThroughTheAuthenticatedCoreClient() throws Exception {
        startConnector();

        publish(waterLevel("153.0"));

        JsonNode write = nextWrite();
        assertThat(write.path("timeSeriesId").asText()).isEqualTo(CORE_SERIES);
        assertThat(write.path("observedAt").asText()).isEqualTo("2026-05-22T06:30:00Z");
        assertThat(write.path("value").asDouble()).isEqualTo(153.0);
        assertThat(tokenRequests.poll()).contains("grant_type=client_credentials", "client_id=local-mqtt-connector");
    }

    @Test
    void keepsMeasurementsInMemoryUntilCoreIsBack() throws Exception {
        startConnector();
        coreAvailable.set(false);

        publish(waterLevel("153.0"));
        await().atMost(Duration.ofSeconds(15)).until(() -> writeAttempts.get() == 1);
        coreAvailable.set(true);

        // The next run writes the value from memory. The message was acknowledged, so the connection stayed up.
        assertThat(nextWrite().path("value").asDouble()).isEqualTo(153.0);
        assertThat(brokerConnects.get()).isOne();
    }

    @Test
    void aRefusedTimeSeriesDoesNotHoldBackOthers() throws Exception {
        startConnector();

        publish(waterLevel("150.0").replace("edis-series", "edis-refused"));
        publish(waterLevel("153.0"));

        assertThat(nextWrite().path("timeSeriesId").asText()).isEqualTo(CORE_SERIES);
        assertThat(refusedAttempts.get()).isPositive();
    }

    @Test
    void brokerQueuesMessagesWhileTheConnectorIsStopped() throws Exception {
        startConnector();
        connector.close();

        publish(waterLevel("153.0"));
        startConnector();

        assertThat(nextWrite().path("value").asDouble()).isEqualTo(153.0);
    }

    @Test
    void retainedMessagesAreSkippedOnEverySubscribe() throws Exception {
        publishRetained(waterLevel("153.0"));

        // A live correction at the same timestamp must not be overwritten by the retained reading.
        startConnector();
        publish(waterLevel("152.0"));
        assertThat(nextWrite().path("value").asDouble()).isEqualTo(152.0);

        connector.close();
        startConnector();
        publish(waterLevel("151.0"));
        assertThat(nextWrite().path("value").asDouble()).isEqualTo(151.0);
        assertThat(writeAttempts.get()).isEqualTo(2);
    }

    @Test
    void skipsMessagesThatCanNeverBeWritten() throws Exception {
        startConnector();

        publish("{bad json}");
        publish(waterLevel("150.0").replace("edis-series", "unmapped-series"));
        publish(waterLevel("151.0").replace("\"unit\":\"cm\"", "\"unit\":\"m\""));
        publish(waterLevel("152.0"));

        assertThat(nextWrite().path("value").asDouble()).isEqualTo(152.0);
        assertThat(writeAttempts.get()).isEqualTo(1);
    }

    /** Starts the connector and waits until it is subscribed, so nothing published later is missed. */
    private void startConnector() throws Exception {
        int connectsBefore = brokerConnects.get();
        connector = ConnectorApplication.start(
                new MqttConnectorModule(), ConnectorConfigDirectory.at(config), PegelHubClientFactory.http());
        await().atMost(Duration.ofSeconds(15)).until(() -> brokerConnects.get() > connectsBefore);
    }

    private static Logger subscriberLog() {
        return (Logger) LoggerFactory.getLogger(MqttSubscriber.class);
    }

    private void publish(String payload) throws Exception {
        publisher.publish(topic, payload.getBytes(StandardCharsets.UTF_8), 1, false);
    }

    private void publishRetained(String payload) throws Exception {
        publisher.publish(topic, payload.getBytes(StandardCharsets.UTF_8), 1, true);
    }

    private JsonNode nextWrite() throws Exception {
        String body = acceptedWrites.poll(20, TimeUnit.SECONDS);
        assertThat(body).as("write to Core").isNotNull();
        return JSON.readTree(body).path("measurements").get(0);
    }

    private static String waterLevel(String value) {
        return """
                {"uuid":"station-uuid","timeseries":{"uuid":"edis-series","longname":"Wasserstand","shortname":"W",
                "unit":"cm","measurement":{"timestamp":"2026-05-22T08:30:00+02:00","value":%s}}}
                """.formatted(value);
    }

    private void writeConfig(String clientId) throws Exception {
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
                    tls: false
                  clientId: "%s"
                  topics: ["%s"]
                """.formatted(coreUrl, coreUrl, BROKER.getHost(), BROKER.getMappedPort(1883), clientId, topic));
        Files.createDirectories(config.resolve("mappings"));
        writeMapping("edis-series", CORE_SERIES);
        writeMapping("edis-refused", REFUSED_SERIES);
    }

    private void writeMapping(String edisTimeSeriesId, String coreTimeSeriesId) throws Exception {
        Files.writeString(config.resolve("mappings/" + edisTimeSeriesId + ".yaml"), """
                edisTimeSeriesId: "%s"
                timeSeriesId: "%s"
                direction: "external-to-core"
                """.formatted(edisTimeSeriesId, coreTimeSeriesId));
    }

    private static String brokerUri() {
        return "tcp://" + BROKER.getHost() + ":" + BROKER.getMappedPort(1883);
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
            writeAttempts.incrementAndGet();
            int status = coreResponse(exchange.getRequestHeaders().getFirst("Authorization"), body);
            if (status == 204) {
                acceptedWrites.offer(body);
            }
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        core.start();
    }

    /** Answers like Core: 503 while it is down, 403 for the refused series, 204 for an authenticated write. */
    private int coreResponse(String authorization, String body) {
        if (!coreAvailable.get()) {
            return 503;
        }
        if (!"Bearer core-token".equals(authorization)) {
            return 401;
        }
        if (body.contains(REFUSED_SERIES)) {
            refusedAttempts.incrementAndGet();
            return 403;
        }
        return 204;
    }
}
