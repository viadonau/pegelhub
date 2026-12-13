package at.pegelhub.connector.mqtt.edis;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** The parts of an EDIS MQTT message that the connector reads; other fields are ignored. */
@JsonIgnoreProperties(ignoreUnknown = true)
record EdisMessage(Timeseries timeseries) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Timeseries(String uuid, String longname, String unit, Sample measurement) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Sample(String timestamp, Double value) {
    }
}
