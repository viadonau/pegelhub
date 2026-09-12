package at.pegelhub.connector.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import at.pegelhub.connector.mqtt.config.*;
import at.pegelhub.connector.mqtt.edis.*;
import at.pegelhub.connector.mqtt.mqtt.*;
import at.pegelhub.connector.mqtt.pegelhub.*;
import at.pegelhub.connector.mqtt.serializer.JsonMessageSerializer;
import at.pegelhub.connector.mqtt.service.*;
import at.pegelhub.connector.mqtt.topic.MqttTopicRegistry;
import at.pegelhub.lib.PegelHubClientFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;

@Tag("integration-test")
class MqttDeliveryIT {
  private static final GenericContainer<?> BROKER = new GenericContainer<>("eclipse-mosquitto:2.0.22")
      .withExposedPorts(1883)
      .withCopyToContainer(Transferable.of("listener 1883\nallow_anonymous true\npersistence false\n"),
          "/mosquitto/config/mosquitto.conf");
  private static final String PAYLOAD = """
      {"uuid":"station-uuid","timeseries":{"uuid":"edis-series","longname":"Wasserstand",
      "shortname":"W","unit":"cm","measurement":{"timestamp":"2026-05-22T08:30:00+02:00","value":153.0}}}
      """;
  private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule());
  @TempDir Path directory;
  private final AtomicBoolean coreAvailable = new AtomicBoolean(true);
  private final AtomicInteger attempts = new AtomicInteger();
  private final LinkedBlockingQueue<String> writes = new LinkedBlockingQueue<>();
  private final LinkedBlockingQueue<String> relays = new LinkedBlockingQueue<>();
  private final LinkedBlockingQueue<String> tokens = new LinkedBlockingQueue<>();
  private RuntimeConfig runtime;
  private HttpServer coreServer;
  private PegelhubCoreClient core;
  private MqttConnection inbound;
  private MqttOutboundConnection outbound;
  private MqttConnectorService service;
  private MqttClient producer;
  private MqttClient observer;

  @BeforeAll static void startBroker() { BROKER.start(); }
  @AfterAll static void stopBroker() { BROKER.stop(); }

  @BeforeEach
  void start() throws Exception {
    coreServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    coreServer.createContext("/token", exchange -> {
      tokens.offer(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
      byte[] response = "{\"access_token\":\"core-token\",\"expires_in\":300}".getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().set("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, response.length);
      exchange.getResponseBody().write(response);
      exchange.close();
    });
    coreServer.createContext("/api/v1/measurements", exchange -> {
      String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
      attempts.incrementAndGet();
      boolean accepted = coreAvailable.get() && "Bearer core-token".equals(
          exchange.getRequestHeaders().getFirst("Authorization"));
      if (accepted) writes.offer(body);
      exchange.sendResponseHeaders(accepted ? 204 : 503, -1);
      exchange.close();
    });
    coreServer.start();
    runtime = new RuntimeConfig();
    String clientId = "in-" + UUID.randomUUID();
    runtime.setMqtt(new MqttProperties(new MqttProperties.Broker(BROKER.getHost(),
        BROKER.getMappedPort(1883)), clientId, 1, false, "", "", 1, true));
    runtime.setOutbound(new MqttOutboundProperties(true, new MqttOutboundProperties.Broker(
        BROKER.getHost(), BROKER.getMappedPort(1883)), "out-" + UUID.randomUUID(), 1, false, "", "", 1));
    runtime.setTopics(new MqttTopicsProperties(List.of("edis/" + clientId)));
    String coreUrl = "http://127.0.0.1:" + coreServer.getAddress().getPort() + "/";
    runtime.setCore(new PegelhubCoreProperties(coreUrl,
        new PegelhubCoreProperties.Authentication(coreUrl + "token", "mqtt-connector", "test-secret"),
        Map.of("edis-series", UUID.fromString("00000000-0000-0000-0000-000000000123"))));
    core = new PegelhubCoreClient(PegelHubClientFactory.http(), runtime);
    buildConnector();
    producer = client("producer");
    observer = client("observer");
    observer.subscribe("pegelhub/wasserstand/station-uuid", (topic, message) ->
        relays.offer(new String(message.getPayload(), StandardCharsets.UTF_8)));
  }

  private void buildConnector() {
    outbound = new MqttOutboundConnection(runtime, directory.resolve("outbound").toString());
    var publisher = new MqttPublisherService(runtime, outbound,
        new JsonMessageSerializer(new tools.jackson.databind.ObjectMapper()));
    var processor = new EdisMessageProcessor(new EdisToWriteMeasurementMapper(runtime), core, publisher);
    inbound = new MqttConnection(runtime, new MqttTopicRegistry(runtime), new EdisMessageParser(JSON),
        processor, directory.resolve("inbound").toString());
    service = new MqttConnectorService(runtime, inbound, outbound);
  }

  @AfterEach
  void stop() throws Exception {
    if (service != null) service.stop();
    if (core != null) core.close();
    for (var client : new MqttClient[] {producer, observer}) {
      if (client != null) {
        if (client.isConnected()) client.disconnect();
        client.close();
      }
    }
    if (coreServer != null) coreServer.stop(0);
  }

  @Test
  void forwardsThroughTheSharedAuthenticatedCoreClientAndRelaysUtc() throws Exception {
    outbound.connect();
    inbound.connect();
    publish(PAYLOAD);
    var write = JSON.readTree(writes.poll(10, TimeUnit.SECONDS)).path("measurements").get(0);
    assertThat(write.path("timeSeriesId").asText()).isEqualTo("00000000-0000-0000-0000-000000000123");
    assertThat(write.path("observedAt").asText()).isEqualTo("2026-05-22T06:30:00Z");
    assertThat(write.path("value").asDouble()).isEqualTo(153.0);
    var relay = JSON.readTree(relays.poll(10, TimeUnit.SECONDS));
    assertThat(relay.path("timestamp").asText()).isEqualTo("2026-05-22T06:30:00Z");
    assertThat(tokens.poll()).contains("grant_type=client_credentials", "client_id=mqtt-connector");
  }

  @Test
  void brokerRedeliversAFailedCoreWriteAfterTheConnectorIsRecreated() throws Exception {
    coreAvailable.set(false);
    outbound.connect();
    inbound.connect();
    publish(PAYLOAD);
    await().atMost(Duration.ofSeconds(10)).until(() -> attempts.get() >= 1 && !inbound.isConnected());
    assertThat(relays).isEmpty();
    service.stop();
    coreAvailable.set(true);
    buildConnector();
    service.start();
    assertThat(writes.poll(15, TimeUnit.SECONDS)).isNotNull();
    assertThat(relays.poll(10, TimeUnit.SECONDS)).isNotNull();
  }

  @Test
  void relayOutageDoesNotAcknowledgeTheInboundMessageAndMalformedInputDoesNotStopConsumption() throws Exception {
    inbound.connect();
    publish(PAYLOAD);
    await().atMost(Duration.ofSeconds(10)).until(() -> attempts.get() >= 1 && !inbound.isConnected());
    assertThat(relays).isEmpty();
    outbound.connect();
    inbound.connect();
    assertThat(relays.poll(10, TimeUnit.SECONDS)).isNotNull();
    writes.clear();
    publish("{bad json}");
    publish(PAYLOAD.replace("\"uuid\":\"edis-series\",", ""));
    publish(PAYLOAD.replace("\"unit\":\"cm\"", "\"unit\":\"m\""));
    publish(PAYLOAD.replace("153.0", "154.0"));
    assertThat(JSON.readTree(writes.poll(10, TimeUnit.SECONDS)).path("measurements").get(0)
        .path("value").asDouble()).isEqualTo(154.0);
  }

  @Test
  void disabledAutostartStaysOfflineUntilExplicitlyEnabled() throws Exception {
    var config = runtime.mqtt();
    runtime.setMqtt(new MqttProperties(config.broker(), config.clientId(), 1, false, "", "", 1, false));
    service.start();
    service.restart();
    assertThat(inbound.isConnected()).isFalse();
    assertThat(outbound.isConnected()).isFalse();
    runtime.setMqtt(config);
    service.restart();
    await().atMost(Duration.ofSeconds(10)).until(inbound::isConnected);
    publish(PAYLOAD);
    assertThat(writes.poll(15, TimeUnit.SECONDS)).isNotNull();
  }

  private void publish(String payload) throws Exception {
    producer.publish(runtime.topics().topics().getFirst(), payload.getBytes(StandardCharsets.UTF_8), 1, false);
  }

  private MqttClient client(String name) throws Exception {
    var client = new MqttClient("tcp://" + BROKER.getHost() + ":" + BROKER.getMappedPort(1883),
        name + "-" + UUID.randomUUID(), new MemoryPersistence());
    client.setTimeToWait(10_000);
    client.connect();
    return client;
  }
}
