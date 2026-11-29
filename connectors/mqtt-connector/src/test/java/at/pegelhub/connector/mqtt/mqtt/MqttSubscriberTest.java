package at.pegelhub.connector.mqtt.mqtt;

import at.pegelhub.connector.mqtt.config.MqttConfig;
import at.pegelhub.connector.mqtt.config.MqttServer;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class MqttSubscriberTest {
    @Test
    void matchesTopicFiltersIncludingEmptyLevels() {
        assertThat(MqttSubscriber.matches("edis/+/level", "edis//level")).isTrue();
        assertThat(MqttSubscriber.matches("edis/+/level", "edis/a/level")).isTrue();
        assertThat(MqttSubscriber.matches("edis/#", "edis")).isTrue();
        assertThat(MqttSubscriber.matches("edis/#", "edis//x/")).isTrue();
        assertThat(MqttSubscriber.matches("#", "edis/a")).isTrue();
        assertThat(MqttSubscriber.matches("edis/a", "edis/a")).isTrue();

        assertThat(MqttSubscriber.matches("edis/+/level", "edis/a/b/level")).isFalse();
        assertThat(MqttSubscriber.matches("edis/+", "edis/a/")).isFalse();
        assertThat(MqttSubscriber.matches("edis/a", "edis/a/b")).isFalse();
        assertThat(MqttSubscriber.matches("edis/a/b", "edis/a")).isFalse();
        assertThat(MqttSubscriber.matches("#", "$SYS/broker")).isFalse();
        assertThat(MqttSubscriber.matches("+/broker", "$SYS/broker")).isFalse();
    }

    @Test
    void retriesWithANewConnectionWhenTheBrokerNeverAnswers() throws Exception {
        List<Socket> accepted = new CopyOnWriteArrayList<>();
        try (ServerSocket silentBroker = new ServerSocket(0, 10, InetAddress.getLoopbackAddress())) {
            Thread acceptor = new Thread(() -> {
                try {
                    while (true) {
                        accepted.add(silentBroker.accept());
                    }
                } catch (Exception closed) {
                    // Server socket closed at the end of the test.
                }
            });
            acceptor.setDaemon(true);
            acceptor.start();
            MqttConfig config = new MqttConfig(
                    new MqttServer("127.0.0.1", silentBroker.getLocalPort(), false, null),
                    "silent-test", 1, List.of("edis/#"));

            try (MqttSubscriber subscriber = new MqttSubscriber(config, payload -> { }, 300)) {
                subscriber.ensureConnected();
                subscriber.ensureConnected();
                subscriber.ensureConnected();
            }

            assertThat(accepted).hasSize(3);
            for (Socket socket : accepted) {
                socket.close();
            }
        }
    }
}
