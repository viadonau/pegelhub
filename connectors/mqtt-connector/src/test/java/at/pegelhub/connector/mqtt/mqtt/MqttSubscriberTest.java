package at.pegelhub.connector.mqtt.mqtt;

import at.pegelhub.connector.mqtt.config.MqttConfig;
import at.pegelhub.connector.mqtt.config.MqttServer;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MqttSubscriberTest {
    private static final int REFUSED = 0x80;

    @Test
    void staysConnectedWhenTheBrokerRefusesOnlySomeTopics() throws Exception {
        MqttClient client = clientGranting(1, REFUSED);

        new MqttSubscriber(config("edis/a", "edis/b"), payload -> { }, client).ensureConnected();

        verify(client, never()).disconnectForcibly(anyLong(), anyLong(), anyBoolean());
    }

    @Test
    void closesTheConnectionWhenTheBrokerRefusesAllTopics() throws Exception {
        MqttClient client = clientGranting(REFUSED);

        new MqttSubscriber(config("edis/a"), payload -> { }, client).ensureConnected();

        verify(client).disconnectForcibly(0, 0, false);
    }

    /** A broker that accepts the connection but never answers it must not block later attempts. */
    @Test
    void retriesWithANewConnectionWhenTheBrokerNeverAnswers() throws Exception {
        List<Socket> accepted = new CopyOnWriteArrayList<>();
        try (ServerSocket silentBroker = new ServerSocket(0, 10, InetAddress.getLoopbackAddress())) {
            acceptConnections(silentBroker, accepted);
            MqttClient client = new MqttClient(
                    "tcp://127.0.0.1:" + silentBroker.getLocalPort(), "silent-test", new MemoryPersistence());
            client.setTimeToWait(300);

            try (MqttSubscriber subscriber = new MqttSubscriber(config("edis/#"), payload -> { }, client)) {
                subscriber.ensureConnected();
                subscriber.ensureConnected();
                subscriber.ensureConnected();
            }

            assertThat(accepted).hasSize(3);
        } finally {
            for (Socket socket : accepted) {
                socket.close();
            }
        }
    }

    @Test
    void rejectsHostnamesPahoCannotConnectTo() {
        MqttConfig config = new MqttConfig(
                new MqttServer("my_broker", 1883, false, null), "test", List.of("edis/#"));

        assertThatThrownBy(() -> new MqttSubscriber(config, payload -> { }))
                .hasMessageContaining("mqtt.server.host");
    }

    private static MqttConfig config(String... topics) {
        return new MqttConfig(new MqttServer("127.0.0.1", 1883, false, null), "test", List.of(topics));
    }

    /** A client that connects and answers the subscription with the given QoS codes. */
    private static MqttClient clientGranting(int... grantedQos) throws Exception {
        MqttClient client = mock(MqttClient.class);
        IMqttToken subscription = mock(IMqttToken.class);
        when(subscription.getGrantedQos()).thenReturn(grantedQos);
        when(client.subscribeWithResponse(any(String[].class), any(int[].class))).thenReturn(subscription);
        return client;
    }

    private static void acceptConnections(ServerSocket server, List<Socket> accepted) {
        Thread acceptor = new Thread(() -> {
            try {
                while (true) {
                    accepted.add(server.accept());
                }
            } catch (Exception closed) {
                // The server socket is closed at the end of the test.
            }
        });
        acceptor.setDaemon(true);
        acceptor.start();
    }
}
