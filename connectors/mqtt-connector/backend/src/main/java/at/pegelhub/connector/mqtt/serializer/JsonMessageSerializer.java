package at.pegelhub.connector.mqtt.serializer;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Serializes outbound MQTT payloads as JSON. */
@Component
@RequiredArgsConstructor
public class JsonMessageSerializer implements MessageSerializer {

  private final ObjectMapper objectMapper;

  /**
   * Converts an outbound payload object into JSON bytes.
   *
   * @param payload internal payload object
   * @return JSON payload bytes
   */
  @Override
  public byte[] serialize(Object payload) {
    try {
      return objectMapper.writeValueAsBytes(payload);
    } catch (Exception e) {
      throw new IllegalArgumentException("Failed to serialize MQTT payload as JSON", e);
    }
  }
}
