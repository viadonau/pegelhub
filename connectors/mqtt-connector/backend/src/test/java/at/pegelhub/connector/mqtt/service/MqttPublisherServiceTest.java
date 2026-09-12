package at.pegelhub.connector.mqtt.service;

import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import at.pegelhub.connector.mqtt.config.MqttOutboundProperties;
import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import at.pegelhub.connector.mqtt.mqtt.MqttOutboundConnection;
import at.pegelhub.connector.mqtt.serializer.MessageSerializer;
import org.junit.jupiter.api.Test;

class MqttPublisherServiceTest {
  private final RuntimeConfig runtime = new RuntimeConfig();
  private final MqttOutboundConnection connection = mock(MqttOutboundConnection.class);
  private final MessageSerializer serializer = mock(MessageSerializer.class);
  private final MqttPublisherService publisher = new MqttPublisherService(runtime, connection, serializer);

  @Test
  void disabledRelayDoesNotSerializeOrAccumulateMessages() {
    configure(false);
    publisher.publish("test/topic", "payload");
    verifyNoInteractions(connection, serializer);
  }

  @Test
  void publishesWithConfiguredQosAndPropagatesDeliveryFailures() {
    configure(true);
    byte[] bytes = new byte[] {1};
    when(serializer.serialize("payload")).thenReturn(bytes);
    publisher.publish("test/topic", "payload");
    verify(connection).publishMessage("test/topic", bytes, 2, false);
    doThrow(new IllegalStateException("Disconnected")).when(connection).publishMessage(any(), any(), anyInt(), anyBoolean());
    assertThatThrownBy(() -> publisher.publish("test/topic", "payload")).isInstanceOf(IllegalStateException.class);
  }

  private void configure(boolean enabled) {
    runtime.setOutbound(new MqttOutboundProperties(enabled,
        new MqttOutboundProperties.Broker("localhost", 1883), "outbound", 2, false, "", "", 1));
  }
}
