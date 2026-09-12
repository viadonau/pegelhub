package at.pegelhub.connector.mqtt.edis;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** EDIS MQTT message containing station, water and timeseries information. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EdisMessage(
    String uuid,
    String number,
    String shortname,
    String state,
    String region,
    String agency,
    EdisWater water,
    EdisTimeseries timeseries) {}
