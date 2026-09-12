package at.pegelhub.connector.mqtt.edis;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.OffsetDateTime;

/** Measurement value and timestamp contained in an EDIS MQTT message. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EdisMeasurement(OffsetDateTime timestamp, Double value) {}
