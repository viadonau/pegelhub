package at.pegelhub.connector.mqtt.config;

import at.pegelhub.lib.config.ConfigValidation;
import at.pegelhub.lib.config.DirectedMapping;
import at.pegelhub.lib.config.MappingDirection;

import java.util.Objects;
import java.util.UUID;

/** Maps one EDIS time series ({@code timeseries.uuid} in the payload) to one Core time series. */
public record EdisMapping(
        String edisTimeSeriesId,
        UUID timeSeriesId,
        MappingDirection direction
) implements DirectedMapping {
    public EdisMapping {
        edisTimeSeriesId = ConfigValidation.requireText(edisTimeSeriesId, "edisTimeSeriesId");
        Objects.requireNonNull(timeSeriesId, "timeSeriesId");
        Objects.requireNonNull(direction, "direction");
    }
}
