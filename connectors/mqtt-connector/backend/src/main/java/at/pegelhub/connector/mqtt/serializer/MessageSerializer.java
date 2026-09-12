package at.pegelhub.connector.mqtt.serializer;

/** Converts internal outbound payloads into MQTT payload bytes. */
public interface MessageSerializer {

  /**
   * Serializes a payload into bytes for MQTT publishing.
   *
   * @param payload internal payload object
   * @return serialized MQTT payload
   */
  byte[] serialize(Object payload);
}
