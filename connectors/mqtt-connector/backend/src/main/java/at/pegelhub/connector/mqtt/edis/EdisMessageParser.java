package at.pegelhub.connector.mqtt.edis;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Parses EDIS MQTT payloads into EDIS message objects. */
@Slf4j
@Component
@RequiredArgsConstructor
public class EdisMessageParser {

  private final ObjectMapper objectMapper;

  /**
   * Parses an MQTT payload into an EDIS message.
   *
   * @param payload MQTT payload bytes
   * @return parsed EDIS message, or empty if the payload cannot be parsed
   */
  public Optional<EdisMessage> parse(byte[] payload) {
    if (payload == null || payload.length == 0 || payload.length > 1_048_576) {
      return Optional.empty();
    }

    if (!looksLikeJson(payload)) {
      log.warn("Skipping non-JSON EDIS MQTT payload with size {} bytes", payload.length);
      return Optional.empty();
    }

    try {
      return Optional.of(objectMapper.readValue(payload, EdisMessage.class));
    } catch (Exception e) {
      log.warn("Skipping malformed EDIS MQTT payload ({} bytes)", payload.length);
      return Optional.empty();
    }
  }

  /**
   * Checks whether a payload appears to contain JSON content.
   *
   * <p>The check is intentionally lightweight and only verifies that the payload starts with '{'
   * and ends with '}'. This is used to safely skip obviously unsupported or binary MQTT payloads
   * before attempting JSON deserialization.
   *
   * @param payload MQTT payload bytes
   * @return true if the payload appears to contain JSON content
   */
  private boolean looksLikeJson(byte[] payload) {
    String content = new String(payload, StandardCharsets.UTF_8).trim();
    return content.startsWith("{") && content.endsWith("}");
  }
}
