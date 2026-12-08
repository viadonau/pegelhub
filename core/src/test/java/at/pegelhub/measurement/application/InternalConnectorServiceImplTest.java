package at.pegelhub.measurement.application;

import at.pegelhub.connector.application.ConnectorService;
import at.pegelhub.connector.domain.ConnectorId;
import at.pegelhub.measurement.domain.Measurement;
import at.pegelhub.measurement.persistence.MeasurementPage;
import at.pegelhub.measurement.persistence.MeasurementRepository;
import at.pegelhub.measuringpoint.application.MeasuringPointService;
import at.pegelhub.measuringpoint.domain.MeasuringPoint;
import at.pegelhub.measuringpoint.domain.MeasuringPointId;
import at.pegelhub.shared.error.MetadataConflictException;
import at.pegelhub.shared.metadata.MetadataStatus;
import at.pegelhub.station.application.StationService;
import at.pegelhub.station.domain.Station;
import at.pegelhub.station.domain.StationId;
import at.pegelhub.stationowner.domain.StationOwnerId;
import at.pegelhub.timeseries.application.TimeSeriesService;
import at.pegelhub.timeseries.application.UpdateTimeSeriesCommand;
import at.pegelhub.timeseries.domain.MeasurementRepresentation;
import at.pegelhub.timeseries.domain.ObservedPropertyCode;
import at.pegelhub.timeseries.domain.SourceAssignment;
import at.pegelhub.timeseries.domain.TimeSeries;
import at.pegelhub.timeseries.domain.TimeSeriesId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InternalConnectorServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-09-13T08:00:00Z");

    private final TimeSeriesId first = new TimeSeriesId(UUID.randomUUID());
    private final TimeSeriesId second = new TimeSeriesId(UUID.randomUUID());
    private final MeasuringPointId point = new MeasuringPointId(UUID.randomUUID());
    private final StationId station = new StationId(UUID.randomUUID());
    private final ConnectorId writer = new ConnectorId(UUID.randomUUID());
    private final ConnectorId otherConnector = new ConnectorId(UUID.randomUUID());

    private final TimeSeriesService timeSeries = mock(TimeSeriesService.class);
    private final MeasuringPointService measuringPoints = mock(MeasuringPointService.class);
    private final StationService stations = mock(StationService.class);
    private final MeasurementRepository measurements = mock(MeasurementRepository.class);
    private final InternalConnectorService internal = new InternalConnectorServiceImpl(
            mock(ConnectorService.class), timeSeries, measuringPoints, stations, measurements,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void activeCatalog() {
        when(measuringPoints.get(point)).thenReturn(
                new MeasuringPoint(point, station, "Point", MetadataStatus.ACTIVE, null, null, null));
        when(stations.get(station)).thenReturn(new Station(
                station, new StationOwnerId(UUID.randomUUID()), "Station", "Danube", MetadataStatus.ACTIVE));
        series(first, null);
        series(second, null);
    }

    @Test
    void seriesOfAWindowShareOnePointBudget() {
        var window = new MeasurementWindow(NOW.minusSeconds(60), NOW, null);
        var rows = List.of(row(1, otherConnector), row(2, otherConnector));
        when(measurements.listCompleteWindow(first, window, 3)).thenReturn(rows);
        when(measurements.listCompleteWindow(second, window, 1)).thenReturn(List.of());

        assertThat(internal.readWindow(List.of(first, second), window, 3))
                .isEqualTo(Map.of(first, rows, second, List.of()));
    }

    @Test
    void inactiveSeriesAreNotRead() {
        when(stations.get(station)).thenReturn(new Station(
                station, new StationOwnerId(UUID.randomUUID()), "Station", "Danube", MetadataStatus.INACTIVE));

        assertThatThrownBy(() -> internal.readWindow(
                List.of(first), new MeasurementWindow(NOW.minusSeconds(60), NOW, null), 10))
                .isInstanceOf(MetadataConflictException.class);
        verify(measurements, never()).listCompleteWindow(any(), any(), anyInt());
    }

    @Test
    void anOutputWithAnotherSourceIsNotTakenOver() {
        series(first, otherConnector);

        assertThatThrownBy(() -> internal.assignOutput(writer, first))
                .isInstanceOf(MetadataConflictException.class)
                .hasMessage("Output series already has a source");
        verify(timeSeries, never()).update(any(), any());
    }

    @Test
    void anOutputMayHoldTheWritersOwnMeasurementsButNoOthers() {
        stored(first, row(1, writer));
        stored(second, row(1, otherConnector));

        internal.assignOutput(writer, first);
        verify(timeSeries).update(first, assignedTo(writer));

        assertThatThrownBy(() -> internal.assignOutput(writer, second))
                .isInstanceOf(MetadataConflictException.class)
                .hasMessage("Output series contains another source's measurements");
        verify(timeSeries, never()).update(second, assignedTo(writer));
    }

    @Test
    void assigningAnOutputReleasesThePreviousOne() {
        var previous = series(first, writer);
        when(timeSeries.list()).thenReturn(List.of(previous));
        stored(second);

        internal.assignOutput(writer, second);

        verify(timeSeries).update(first, new UpdateTimeSeriesCommand(MetadataStatus.ACTIVE, null));
        verify(timeSeries).update(second, assignedTo(writer));
    }

    @Test
    void onlyTheSourceOfASeriesWritesToIt() {
        series(first, writer);
        series(second, otherConnector);

        internal.writeOutput(writer, first, NOW.minusSeconds(60), 8);
        verify(measurements).storeMeasurements(List.of(
                new Measurement(first, NOW.minusSeconds(60), NOW, 8, writer)));

        assertThatThrownBy(() -> internal.writeOutput(writer, second, NOW, 8))
                .isInstanceOf(MetadataConflictException.class);
    }

    private TimeSeries series(TimeSeriesId id, ConnectorId source) {
        var series = new TimeSeries(id, point, new ObservedPropertyCode("water-level"), MetadataStatus.ACTIVE,
                source == null ? null : new SourceAssignment(source, MeasurementRepresentation.CANONICAL));
        when(timeSeries.get(id)).thenReturn(series);
        return series;
    }

    private void stored(TimeSeriesId id, MeasurementReadRow... rows) {
        when(measurements.listMeasurements(argThat(
                query -> query != null && query.timeSeriesId().equals(id))))
                .thenReturn(new MeasurementPage(false, List.of(rows)));
    }

    private static MeasurementReadRow row(double value, ConnectorId connector) {
        return new MeasurementReadRow(NOW.minusSeconds(30), value, connector);
    }

    private static UpdateTimeSeriesCommand assignedTo(ConnectorId writer) {
        return new UpdateTimeSeriesCommand(
                MetadataStatus.ACTIVE, new SourceAssignment(writer, MeasurementRepresentation.CANONICAL));
    }
}
