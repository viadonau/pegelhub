package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.DirectedMapping;
import at.pegelhub.lib.config.MappingDirection;

import java.util.Objects;
import java.util.UUID;

/**
 * Maps one EDIS time series ({@code timeseries.uuid} in the payload) to one Core time series. Both ids are
 * UUIDs, like ICC's external ids, so a mistyped id fails at startup and matching ignores case.
 */
public record EdisMapping(
        UUID edisTimeSeriesId,
        UUID timeSeriesId,
        MappingDirection direction
) implements DirectedMapping {
    public EdisMapping {
        Objects.requireNonNull(edisTimeSeriesId, "edisTimeSeriesId");
        Objects.requireNonNull(timeSeriesId, "timeSeriesId");
        Objects.requireNonNull(direction, "direction");
    }
}
