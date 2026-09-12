package at.pegelhub.connector.mqtt.serializer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

public class JsonMessageSerializerTest {
  private final JsonMessageSerializer serializer = new JsonMessageSerializer(new ObjectMapper());

  @Test
  void serializeShouldConvertPayloadToJsonBytes() {
    Map<String, Object> payload = Map.of("value", 123.45, "source", "test");
    byte[] result = serializer.serialize(payload);

    String json = new String(result, StandardCharsets.UTF_8);

    assertThat(json).contains("\"value\":123.45");
    assertThat(json).contains("\"source\":\"test\"");
  }

  @Test
  void serializeShouldThrowExceptionForUnserializablePayload() {
    Object unserializablePayload =
        new Object() {
          public Object getSelf() {
            return this;
          }
        };

    assertThatThrownBy(() -> serializer.serialize(unserializablePayload))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Failed to serialize MQTT payload as JSON");
  }
}
