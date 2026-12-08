package at.pegelhub.measurement.application;

import at.pegelhub.connector.domain.ConnectorId;
import at.pegelhub.timeseries.domain.TimeSeries;
import at.pegelhub.timeseries.domain.TimeSeriesId;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Data-hub access for writers that run inside Core, such as QA profiles. Each writer is an internal connector:
 * it has no Keycloak client, never writes over HTTP, and writes only to the series whose source it is. All
 * values are in canonical units. Interim model until every writer shares one source table (ADR 0013).
 */
public interface InternalConnectorService {

    /** Registers a new writer, identified by its connector ID from now on. */
    ConnectorId register(String name);

    /** Returns the series, or fails unless it, its measuring point and its station are active. */
    TimeSeries requireActive(TimeSeriesId id);

    /**
     * Makes {@code output} the only series the writer is the source of; null just releases the current one.
     * A new output must be active, have no other source and hold no other source's measurements.
     */
    void assignOutput(ConnectorId writer, TimeSeriesId output);

    /**
     * Reads every measurement of the given series in the half-open window; a series without any has an empty
     * list. Fails instead of returning part of the window if they hold more than {@code maxPoints} together.
     */
    Map<TimeSeriesId, List<MeasurementReadRow>> readWindow(
            List<TimeSeriesId> series, MeasurementWindow window, int maxPoints);

    /**
     * Writes one value at its observation time; writing the same series and time again replaces the value.
     * If the call fails in transport, the value may still have been stored.
     */
    void writeOutput(ConnectorId writer, TimeSeriesId output, Instant observedAt, double value);
}
