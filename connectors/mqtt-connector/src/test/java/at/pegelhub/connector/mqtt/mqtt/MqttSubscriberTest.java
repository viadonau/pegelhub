package at.pegelhub.connector.mqtt.mqtt;

import org.junit.jupiter.api.Test;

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
}
