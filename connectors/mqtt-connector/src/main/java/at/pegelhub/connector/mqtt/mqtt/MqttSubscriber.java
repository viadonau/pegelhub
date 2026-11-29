package at.pegelhub.connector.mqtt.mqtt;

import at.pegelhub.connector.mqtt.config.MqttAuthentication;
import at.pegelhub.connector.mqtt.config.MqttConfig;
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
 *
 * <p>Threading: {@link #ensureConnected()} and {@link #close()} run on the connector scheduler;
 * Paho invokes the {@link Callback} on its own thread.
 */
public final class MqttSubscriber implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(MqttSubscriber.class);
    private static final long OPERATION_TIMEOUT_MILLIS = 30_000;
    private static final long DISCONNECT_QUIESCE_MILLIS = 1_000;
    private static final int CONNECT_TIMEOUT_SECONDS = 10;
    private static final int KEEP_ALIVE_SECONDS = 30;
    /** SUBACK return code for a refused topic filter (MQTT 3.1.1 §3.9.3). */
    private static final int SUBSCRIPTION_REFUSED = 0x80;

    private final MqttConfig config;
    private final String serverUri;
    private final Consumer<byte[]> handler;
    private final MqttClient client;
    private boolean closed;
    /** Set once the topics are subscribed on the current connection; cleared by Paho on connection loss. */
    private volatile boolean subscribed;

    public MqttSubscriber(MqttConfig config, Consumer<byte[]> handler) throws MqttException {
        this(config, handler, OPERATION_TIMEOUT_MILLIS);
    }

    MqttSubscriber(MqttConfig config, Consumer<byte[]> handler, long operationTimeoutMillis)
            throws MqttException {
        this.config = Objects.requireNonNull(config, "config");
        this.handler = Objects.requireNonNull(handler, "handler");
        this.serverUri = config.server().serverUri();
        this.client = new MqttClient(serverUri, config.clientId(), new MemoryPersistence());
        client.setTimeToWait(operationTimeoutMillis);
        client.setCallback(new Callback());
    }

    /** Connects and subscribes unless already subscribed. Failures are logged and retried by the caller. */
    public synchronized void ensureConnected() {
        if (closed || (subscribed && client.isConnected())) {
            return;
        }
        try {
            connectIfDisconnected();
            subscribeToConfiguredTopics();
            subscribed = true;
        } catch (MqttException e) {
            LOG.warn("MQTT broker {} unavailable ({}); retrying", serverUri, e.getMessage());
            disconnectQuietly();
        }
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

    private void connectIfDisconnected() throws MqttException {
        // A connect that timed out locally can still complete in the background; then only subscribe.
        if (client.isConnected()) {
            return;
        }
        // If it is still pending (a broker that never sends CONNACK), Paho rejects a new connect.
        cancelPendingConnect();
        client.connect(connectOptions());
    }

    private MqttConnectOptions connectOptions() {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(false);
        // Reconnects are driven by ensureConnected so they always resubscribe on the connector's schedule.
        options.setAutomaticReconnect(false);
        options.setConnectionTimeout(CONNECT_TIMEOUT_SECONDS);
        options.setKeepAliveInterval(KEEP_ALIVE_SECONDS);
        // Despite its name, this enables hostname verification for ssl:// connections too.
        options.setHttpsHostnameVerificationEnabled(true);
        MqttAuthentication authentication = config.server().authentication();
        if (authentication != null) {
            options.setUserName(authentication.username());
            options.setPassword(authentication.password().toCharArray());
        }
        return options;
    }

    private void subscribeToConfiguredTopics() throws MqttException {
        List<String> topics = config.topics();
        int[] grantedQos = new int[topics.size()];
        Arrays.fill(grantedQos, config.qos());
        // Paho replaces the requested QoS values with the granted ones, and throws only when the
        // single filter of a one-topic subscription is refused.
        client.subscribe(topics.toArray(String[]::new), grantedQos);

        int granted = 0;
        for (int i = 0; i < grantedQos.length; i++) {
            if (grantedQos[i] == SUBSCRIPTION_REFUSED) {
                LOG.warn("MQTT broker {} refused subscription {}", serverUri, topics.get(i));
                continue;
            }
            granted++;
            if (grantedQos[i] < config.qos()) {
                LOG.warn("MQTT broker {} granted only QoS {} for {}; messages can be lost",
                        serverUri, grantedQos[i], topics.get(i));
            }
        }
        if (granted == 0) {
            throw new MqttException(MqttException.REASON_CODE_SUBSCRIBE_FAILED);
        }
        LOG.info("Connected to MQTT broker {} with {} of {} subscription(s)",
                serverUri, granted, topics.size());
    }

    private void cancelPendingConnect() {
        try {
            client.disconnectForcibly(0, 0, false);
        } catch (MqttException e) {
            LOG.debug("No pending MQTT connection to cancel: {}", e.getMessage());
        }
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

    private boolean isConfiguredTopic(String topic) {
        return config.topics().stream().anyMatch(filter -> matches(filter, topic));
    }

    /** MQTT 3.1.1 §4.7 topic matching, including empty levels such as {@code edis//level}. */
    static boolean matches(String filter, String topic) {
        // Filters starting with a wildcard never match system topics such as $SYS/...
        if (topic.startsWith("$") && (filter.startsWith("+") || filter.startsWith("#"))) {
            return false;
        }
        String[] filterLevels = filter.split("/", -1);
        String[] topicLevels = topic.split("/", -1);
        for (int i = 0; i < filterLevels.length; i++) {
            String filterLevel = filterLevels[i];
            // '#' matches the rest, including the parent level itself ("edis/#" matches "edis").
            if (filterLevel.equals("#")) {
                return true;
            }
            if (i >= topicLevels.length) {
                return false;
            }
            if (!filterLevel.equals("+") && !filterLevel.equals(topicLevels[i])) {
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
            if (!isConfiguredTopic(topic)) {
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
            // Only called for messages this client publishes; the connector never publishes.
        }
    }
}
