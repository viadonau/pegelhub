package at.pegelhub.connector.mqtt.mqtt;

import at.pegelhub.connector.mqtt.config.MqttBrokerConfig;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.MqttTopic;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Subscribes to the inbound broker and hands each payload to the processor before acknowledging it.
 *
 * <p>Delivery relies on the broker's persistent session ({@code cleanSession=false} with a stable
 * client id): a message is acknowledged only after the handler returns, so a handler failure closes
 * the connection and the broker redelivers the message after the next connect. Paho's own
 * in-flight state is kept in memory because the connector runner mounts no writable volume.
 */
public final class MqttSubscriber implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(MqttSubscriber.class);
    private static final long OPERATION_TIMEOUT_MILLIS = 30_000;
    private static final long DISCONNECT_QUIESCE_MILLIS = 1_000;

    private final MqttBrokerConfig config;
    private final Consumer<byte[]> handler;
    private final MqttClient client;
    private boolean closed;

    public MqttSubscriber(MqttBrokerConfig config, Consumer<byte[]> handler) throws MqttException {
        this.config = Objects.requireNonNull(config, "config");
        this.handler = Objects.requireNonNull(handler, "handler");
        this.client = new MqttClient(config.serverUri(), config.clientId(), new MemoryPersistence());
        client.setTimeToWait(OPERATION_TIMEOUT_MILLIS);
        client.setCallback(new Callback());
    }

    /** Connects and subscribes unless already connected. Failures are logged and retried by the caller. */
    public synchronized void ensureConnected() {
        if (closed || client.isConnected()) {
            return;
        }
        try {
            client.connect(connectOptions());
            List<String> topics = config.topics();
            int[] qos = new int[topics.size()];
            Arrays.fill(qos, config.qos());
            client.subscribe(topics.toArray(String[]::new), qos);
            LOG.info("Connected to MQTT broker {} with {} subscription(s)", config.serverUri(), topics.size());
        } catch (MqttException e) {
            LOG.warn("MQTT broker {} unavailable ({}); retrying in {}",
                    config.serverUri(), e.getMessage(), config.reconnectDelay());
            disconnectQuietly();
        }
    }

    public boolean isConnected() {
        return client.isConnected();
    }

    @Override
    public synchronized void close() {
        closed = true;
        disconnectQuietly();
        try {
            client.close(true);
        } catch (MqttException e) {
            LOG.warn("Failed to close MQTT client: {}", e.getMessage());
        }
    }

    private MqttConnectOptions connectOptions() {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(false);
        options.setAutomaticReconnect(false);
        options.setConnectionTimeout(10);
        options.setKeepAliveInterval(30);
        options.setHttpsHostnameVerificationEnabled(true);
        if (config.username() != null) {
            options.setUserName(config.username());
        }
        if (config.password() != null) {
            options.setPassword(config.password().toCharArray());
        }
        return options;
    }

    private void disconnectQuietly() {
        if (!client.isConnected()) {
            return;
        }
        try {
            client.disconnect(DISCONNECT_QUIESCE_MILLIS);
        } catch (MqttException e) {
            LOG.debug("MQTT disconnect failed: {}", e.getMessage());
        }
    }

    private boolean subscribedTo(String topic) {
        return config.topics().stream().anyMatch(filter -> MqttTopic.isMatched(filter, topic));
    }

    private final class Callback implements MqttCallback {
        @Override
        public void connectionLost(Throwable cause) {
            LOG.warn("MQTT connection lost ({}); unacknowledged messages are redelivered after reconnect",
                    cause == null ? "no cause" : cause.toString());
        }

        @Override
        public void messageArrived(String topic, MqttMessage message) {
            // A stored session can still carry a subscription that has since been removed from config.
            if (!subscribedTo(topic)) {
                LOG.debug("Ignoring message on unconfigured topic {}", topic);
                return;
            }
            // Returning acknowledges the message. Core failures must propagate so it is redelivered.
            handler.accept(message.getPayload());
        }

        @Override
        public void deliveryComplete(IMqttDeliveryToken token) {
        }
    }
}
