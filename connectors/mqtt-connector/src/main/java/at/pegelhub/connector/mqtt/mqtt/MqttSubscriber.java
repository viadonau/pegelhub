package at.pegelhub.connector.mqtt.mqtt;

import at.pegelhub.connector.mqtt.config.MqttBrokerConfig;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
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
 * in-flight state is kept in memory because the connector runner mounts no writable volume, which
 * is why subscriptions are limited to QoS 1.
 *
 * <p>Retained messages are skipped. With a persistent session every new reading arrives through the
 * established subscription; a delivery flagged as retained is the broker replaying the topic's last
 * retained value after (re)subscribing, which could overwrite a newer correction at the same timestamp.
 */
public final class MqttSubscriber implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(MqttSubscriber.class);
    private static final long OPERATION_TIMEOUT_MILLIS = 30_000;
    private static final long DISCONNECT_QUIESCE_MILLIS = 1_000;
    private static final int SUBSCRIPTION_REFUSED = 0x80;

    private final MqttBrokerConfig config;
    private final Consumer<byte[]> handler;
    private final MqttClient client;
    private boolean closed;
    private volatile boolean subscribed;

    public MqttSubscriber(MqttBrokerConfig config, Consumer<byte[]> handler) throws MqttException {
        this(config, handler, OPERATION_TIMEOUT_MILLIS);
    }

    MqttSubscriber(MqttBrokerConfig config, Consumer<byte[]> handler, long operationTimeoutMillis)
            throws MqttException {
        this.config = Objects.requireNonNull(config, "config");
        this.handler = Objects.requireNonNull(handler, "handler");
        this.client = new MqttClient(config.serverUri(), config.clientId(), new MemoryPersistence());
        client.setTimeToWait(operationTimeoutMillis);
        client.setCallback(new Callback());
    }

    /** Connects and subscribes unless already subscribed. Failures are logged and retried by the caller. */
    public synchronized void ensureConnected() {
        if (closed || (subscribed && client.isConnected())) {
            return;
        }
        try {
            // A connect that timed out locally may still complete in the background; then only subscribe.
            // If it is still pending (a broker that never sends CONNACK), cancel it before trying again.
            if (!client.isConnected()) {
                cancelPendingConnect();
                client.connect(connectOptions());
            }
            subscribe();
            subscribed = true;
        } catch (MqttException e) {
            LOG.warn("MQTT broker {} unavailable ({}); retrying in {}",
                    config.serverUri(), e.getMessage(), config.reconnectDelay());
            disconnectQuietly();
        }
    }

    private void cancelPendingConnect() {
        try {
            client.disconnectForcibly(0, 0, false);
        } catch (MqttException e) {
            LOG.debug("No pending MQTT connection to cancel: {}", e.getMessage());
        }
    }

    private void subscribe() throws MqttException {
        List<String> topics = config.topics();
        int[] qos = new int[topics.size()];
        Arrays.fill(qos, config.qos());
        // Paho overwrites the array with the granted QoS and throws only when a single filter is refused.
        client.subscribe(topics.toArray(String[]::new), qos);
        int granted = 0;
        for (int i = 0; i < qos.length; i++) {
            if (qos[i] == SUBSCRIPTION_REFUSED) {
                LOG.warn("MQTT broker {} refused subscription {}", config.serverUri(), topics.get(i));
            } else {
                granted++;
                if (qos[i] < config.qos()) {
                    LOG.warn("MQTT broker {} granted only QoS {} for {}; messages can be lost",
                            config.serverUri(), qos[i], topics.get(i));
                }
            }
        }
        if (granted == 0) {
            throw new MqttException(MqttException.REASON_CODE_SUBSCRIBE_FAILED);
        }
        LOG.info("Connected to MQTT broker {} with {} of {} subscription(s)",
                config.serverUri(), granted, topics.size());
    }

    public boolean isConnected() {
        return client.isConnected();
    }

    @Override
    public synchronized void close() {
        closed = true;
        disconnectQuietly();
        cancelPendingConnect();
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
        return config.topics().stream().anyMatch(filter -> matches(filter, topic));
    }

    /** MQTT 3.1.1 §4.7 topic matching, including empty levels such as {@code edis//level}. */
    static boolean matches(String filter, String topic) {
        if (topic.startsWith("$") && (filter.startsWith("+") || filter.startsWith("#"))) {
            return false;
        }
        String[] filterLevels = filter.split("/", -1);
        String[] topicLevels = topic.split("/", -1);
        for (int i = 0; i < filterLevels.length; i++) {
            if (filterLevels[i].equals("#")) {
                return true;
            }
            if (i >= topicLevels.length
                    || (!filterLevels[i].equals("+") && !filterLevels[i].equals(topicLevels[i]))) {
                return false;
            }
        }
        return filterLevels.length == topicLevels.length;
    }

    private final class Callback implements MqttCallback {
        @Override
        public void connectionLost(Throwable cause) {
            subscribed = false;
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
            if (message.isRetained()) {
                LOG.debug("Skipping retained replay on {}", topic);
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
