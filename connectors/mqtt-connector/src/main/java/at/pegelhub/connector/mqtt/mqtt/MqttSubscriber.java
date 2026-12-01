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
import java.util.function.Consumer;

/**
 * Subscribes to the configured topics and passes each message to a handler, at least once.
 *
 * <p>The broker keeps a persistent session for the client id, and a message is acknowledged only after
 * the handler returns. If the handler throws, Paho closes the connection without acknowledging, and the
 * broker redelivers the message after the next connect. Subscriptions use QoS 1: QoS 2 would need Paho
 * state that survives a restart, but the connector runner mounts no writable volume.
 *
 * <p>Retained messages are skipped. Every subscribe makes the broker replay them, and a replay could
 * overwrite a newer correction at the same timestamp. New readings arrive through the persistent session.
 */
public final class MqttSubscriber implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(MqttSubscriber.class);
    private static final int QOS = 1;
    /** SUBACK code for a refused topic filter (MQTT 3.1.1, section 3.9.3). */
    private static final int REFUSED = 0x80;
    /** For connecting and subscribing; by default Paho waits forever. */
    private static final long OPERATION_TIMEOUT_MILLIS = 30_000;
    /** How long shutdown waits for the Core write in progress; an unfinished one is redelivered. */
    private static final long DISCONNECT_QUIESCE_MILLIS = 1_000;

    private final MqttConfig config;
    private final Consumer<byte[]> handler;
    private final MqttClient client;

    public MqttSubscriber(MqttConfig config, Consumer<byte[]> handler) throws MqttException {
        this(config, handler, createClient(config));
    }

    MqttSubscriber(MqttConfig config, Consumer<byte[]> handler, MqttClient client) {
        this.config = config;
        this.handler = handler;
        this.client = client;
        client.setCallback(new Callback());
    }

    private static MqttClient createClient(MqttConfig config) throws MqttException {
        MqttClient client = new MqttClient(config.server().serverUri(), config.clientId(), new MemoryPersistence());
        client.setTimeToWait(OPERATION_TIMEOUT_MILLIS);
        return client;
    }

    /** Connects and subscribes unless connected. A failure is logged; the next call tries again. */
    public void ensureConnected() {
        if (client.isConnected()) {
            return;
        }
        try {
            client.connect(connectOptions());
            subscribe();
        } catch (Exception e) {
            // Any failure: a client left connected but not subscribed would never be retried.
            LOG.warn("MQTT connection to {} failed ({}); retrying", client.getServerURI(), e.toString());
            abortConnection();
        }
    }

    /** Disconnects; the broker keeps the session and queues messages until the next start. */
    @Override
    public void close() throws MqttException {
        if (client.isConnected()) {
            client.disconnect(DISCONNECT_QUIESCE_MILLIS);
        }
        client.close();
    }

    private MqttConnectOptions connectOptions() {
        // Paho's defaults also apply: it verifies the TLS hostname and does not reconnect on its own.
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(false); // keeps the broker session
        MqttAuthentication authentication = config.server().authentication();
        if (authentication != null) {
            options.setUserName(authentication.username());
            options.setPassword(authentication.password().toCharArray());
        }
        return options;
    }

    /** Subscribes to all topics. A refused topic is only logged, unless the broker refuses all of them. */
    private void subscribe() throws MqttException {
        String[] topics = config.topics().toArray(String[]::new);
        int[] requestedQos = new int[topics.length];
        Arrays.fill(requestedQos, QOS);

        int[] grantedQos = client.subscribeWithResponse(topics, requestedQos).getGrantedQos();
        warnAboutLimitedGrants(topics, grantedQos);

        long granted = Arrays.stream(grantedQos).filter(qos -> qos != REFUSED).count();
        if (granted == 0) {
            throw new MqttException(MqttException.REASON_CODE_SUBSCRIBE_FAILED);
        }
        LOG.info("Connected to MQTT broker {} with {} of {} topic(s)",
                client.getServerURI(), granted, topics.length);
    }

    private static void warnAboutLimitedGrants(String[] topics, int[] grantedQos) {
        for (int i = 0; i < topics.length; i++) {
            if (grantedQos[i] == REFUSED) {
                LOG.warn("MQTT broker refused the subscription to {}", topics[i]);
            } else if (grantedQos[i] < QOS) {
                LOG.warn("MQTT broker granted only QoS {} for {}; its messages can be lost", grantedQos[i], topics[i]);
            }
        }
    }

    /** Closes the failed connection. A connect still waiting for the broker would block every later one. */
    private void abortConnection() {
        try {
            client.disconnectForcibly(0, 0, false);
        } catch (MqttException e) {
            LOG.debug("Closing the failed MQTT connection failed: {}", e.toString());
        }
    }

    private final class Callback implements MqttCallback {
        @Override
        public void messageArrived(String topic, MqttMessage message) {
            if (message.isRetained()) {
                LOG.debug("Skipping retained message on {}", topic);
                return;
            }
            // Returning normally acknowledges the message.
            handler.accept(message.getPayload());
        }

        @Override
        public void connectionLost(Throwable cause) {
            LOG.warn("MQTT connection lost ({}); unacknowledged messages are redelivered after reconnect",
                    cause.toString());
        }

        @Override
        public void deliveryComplete(IMqttDeliveryToken token) {
            // The connector never publishes.
        }
    }
}
