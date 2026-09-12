package at.pegelhub.connector.mqtt.edis;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Water metadata contained in an EDIS MQTT message. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EdisWater(String shortname) {}
