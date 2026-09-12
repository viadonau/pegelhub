package at.pegelhub.connector.mqtt.edis;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Timeseries metadata contained in an EDIS MQTT message. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EdisTimeseries(
    String uuid,
    String shortname,
    String longname,
    String unit,
    Double equidistance,
    EdisMeasurement measurement) {}
