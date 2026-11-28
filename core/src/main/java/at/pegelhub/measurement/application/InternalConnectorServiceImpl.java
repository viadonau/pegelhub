package at.pegelhub.measurement.application;

import at.pegelhub.connector.application.ConnectorService;
import at.pegelhub.connector.application.CreateConnectorCommand;
import at.pegelhub.connector.domain.ConnectorId;
import at.pegelhub.connector.domain.ConnectorType;
import at.pegelhub.measurement.domain.Measurement;
import at.pegelhub.measurement.persistence.MeasurementRepository;
import at.pegelhub.measuringpoint.application.MeasuringPointService;
import at.pegelhub.shared.error.MetadataConflictException;
import at.pegelhub.shared.metadata.MetadataStatus;
import at.pegelhub.station.application.StationService;
import at.pegelhub.timeseries.application.TimeSeriesService;
import at.pegelhub.timeseries.application.UpdateTimeSeriesCommand;
import at.pegelhub.timeseries.domain.MeasurementRepresentation;
import at.pegelhub.timeseries.domain.SourceAssignment;
import at.pegelhub.timeseries.domain.TimeSeries;
import at.pegelhub.timeseries.domain.TimeSeriesId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static java.util.Objects.requireNonNull;

@Service
class InternalConnectorServiceImpl implements InternalConnectorService {

    /** The range InfluxDB can store. */
    private static final MeasurementWindow ALL_TIME = new MeasurementWindow(
            Instant.parse("1678-01-01T00:00:00Z"), Instant.parse("2262-01-01T00:00:00Z"), null);

    private final ConnectorService connectors;
    private final TimeSeriesService timeSeries;
    private final MeasuringPointService measuringPoints;
    private final StationService stations;
    private final MeasurementRepository measurements;
    private final Clock clock;

    InternalConnectorServiceImpl(
            ConnectorService connectors,
            TimeSeriesService timeSeries,
            MeasuringPointService measuringPoints,
            StationService stations,
            MeasurementRepository measurements,
            Clock clock) {
        this.connectors = requireNonNull(connectors);
        this.timeSeries = requireNonNull(timeSeries);
        this.measuringPoints = requireNonNull(measuringPoints);
        this.stations = requireNonNull(stations);
        this.measurements = requireNonNull(measurements);
        this.clock = requireNonNull(clock);
    }

    @Override
    public ConnectorId register(String name) {
        return connectors.create(new CreateConnectorCommand(name, ConnectorType.INTERNAL)).id();
    }

    @Override
    public TimeSeries requireActive(TimeSeriesId id) {
        var series = timeSeries.get(id);
        var point = measuringPoints.get(series.measuringPointId());
        var station = stations.get(point.stationId());

        if (series.status() != MetadataStatus.ACTIVE
                || point.status() != MetadataStatus.ACTIVE
                || station.status() != MetadataStatus.ACTIVE) {
            throw new MetadataConflictException("Time series, measuring point and station must be active");
        }
        return series;
    }

    @Override
    @Transactional
    public void assignOutput(ConnectorId writer, TimeSeriesId output) {
        for (var series : timeSeries.list()) {
            if (writer.equals(series.sourceConnectorId()) && !series.id().equals(output)) {
                timeSeries.update(series.id(), new UpdateTimeSeriesCommand(series.status(), null));
            }
        }
        if (output != null) {
            claim(writer, output);
        }
    }

    private void claim(ConnectorId writer, TimeSeriesId output) {
        var series = requireActive(output);
        if (writer.equals(series.sourceConnectorId())) {
            return;
        }
        if (series.sourceAssignment() != null) {
            throw new MetadataConflictException("Output series already has a source");
        }
        requireNoForeignMeasurements(writer, output);

        timeSeries.update(output, new UpdateTimeSeriesCommand(
                series.status(), new SourceAssignment(writer, MeasurementRepresentation.CANONICAL)));
    }

    /** The newest value decides, because only recent ones could share a timestamp with the writer's own. */
    private void requireNoForeignMeasurements(ConnectorId writer, TimeSeriesId output) {
        var newest = measurements.listMeasurements(
                new MeasurementListQuery(output, ALL_TIME, MeasurementOrder.DESC, 1)).measurements();
        if (newest.stream().anyMatch(row -> !row.submittedByConnectorId().equals(writer))) {
            throw new MetadataConflictException("Output series contains another source's measurements");
        }
    }

    @Override
    public Map<TimeSeriesId, List<MeasurementReadRow>> readWindow(
            List<TimeSeriesId> series, MeasurementWindow window, int maxPoints) {
        var result = new HashMap<TimeSeriesId, List<MeasurementReadRow>>();
        int remaining = maxPoints;

        for (var id : series) {
            requireActive(id);

            var rows = measurements.listCompleteWindow(id, window, remaining);
            remaining -= rows.size();
            result.put(id, rows);
        }
        return result;
    }

    @Override
    public void writeOutput(ConnectorId writer, TimeSeriesId output, Instant observedAt, double value) {
        if (!writer.equals(requireActive(output).sourceConnectorId())) {
            throw new MetadataConflictException("Output series has another source");
        }

        measurements.storeMeasurements(List.of(
                new Measurement(output, observedAt, clock.instant(), value, writer)));
    }
}
