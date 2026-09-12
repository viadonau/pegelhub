package at.pegelhub.connector.mqtt.service;

import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import at.pegelhub.connector.mqtt.mqtt.MqttOutboundConnection;
import at.pegelhub.connector.mqtt.serializer.MessageSerializer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Optional synchronous relay; the inbound delivery is acknowledged only after it succeeds. */
@Service
@RequiredArgsConstructor
public class MqttPublisherService {
  private final RuntimeConfig runtime;
  private final MqttOutboundConnection connection;
  private final MessageSerializer serializer;

  public void publish(String topic, Object payload) {
    if (!runtime.outbound().enabled()) return;
    connection.publishMessage(topic, serializer.serialize(payload), runtime.outbound().qos(), false);
  }
}
