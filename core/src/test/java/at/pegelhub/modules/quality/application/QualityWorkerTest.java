package at.pegelhub.modules.quality.application;

import at.pegelhub.connector.domain.ConnectorId;
import at.pegelhub.measurement.application.InternalConnectorService;
import at.pegelhub.measurement.application.MeasurementReadRow;
import at.pegelhub.measurement.application.MeasurementWindow;
import at.pegelhub.modules.quality.domain.QualityDefinition;
import at.pegelhub.modules.quality.domain.QualityEvaluator;
import at.pegelhub.modules.quality.domain.QualityRules;
import at.pegelhub.modules.quality.domain.StartedRun;
import at.pegelhub.modules.quality.persistence.QualityRepository;
import at.pegelhub.shared.error.MetadataConflictException;
import at.pegelhub.timeseries.domain.TimeSeriesId;
import com.influxdb.exceptions.InfluxException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class QualityWorkerTest {

    private static final Instant NOW = Instant.parse("2026-09-13T10:00:00Z");

    private final TimeSeriesId input = new TimeSeriesId(UUID.randomUUID());
    private final TimeSeriesId output = new TimeSeriesId(UUID.randomUUID());
    private final StartedRun run = new StartedRun(UUID.randomUUID(), new QualityDefinition(
            List.of(input.value()), QualityRules.NONE, 1200, 60, output.value()), NOW);
    private final ConnectorId writer = new ConnectorId(run.profileId());

    private final QualityRepository repository = mock(QualityRepository.class);
    private final QualityRunRecorder recorder = mock(QualityRunRecorder.class);
    private final InternalConnectorService connectors = mock(InternalConnectorService.class);
    private final QualityWorker worker = new QualityWorker(repository, recorder, connectors,
            new QualityProperties(true, 30, 730), Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void oneDueRun() {
        when(repository.startDueRun(NOW)).thenReturn(Optional.of(run));
    }

    @Test
    void writesTheOutputAndThenSavesTheRun() {
        var window = new MeasurementWindow(NOW.minusSeconds(1200), NOW, null);
        var observedAt = NOW.minusSeconds(60);
        when(connectors.readWindow(eq(List.of(input)), eq(window), anyInt()))
                .thenReturn(Map.of(input, List.of(new MeasurementReadRow(observedAt, 8, writer))));

        worker.runNextDueProfile();

        var order = inOrder(connectors, recorder);
        order.verify(connectors).writeOutput(writer, output, observedAt, 8);
        order.verify(recorder).record(run, new QualityEvaluator.Result(
                List.of(), new QualityEvaluator.Output(observedAt, 8)), null);
    }

    @Test
    void savesWhyTheOutputCouldNotBeWritten() {
        when(connectors.readWindow(any(), any(), anyInt()))
                .thenReturn(Map.of(input, List.of(new MeasurementReadRow(NOW, 8, writer))));
        doThrow(new MetadataConflictException("Output series has another source"))
                .when(connectors).writeOutput(any(), any(), any(), anyDouble());

        worker.runNextDueProfile();

        verify(recorder).record(eq(run), any(), eq("Output series has another source"));
    }

    @Test
    void savesAFailedReadWithoutConnectionDetails() {
        when(connectors.readWindow(any(), any(), anyInt()))
                .thenThrow(new InfluxException("Failed to connect to data-db:8086"));

        worker.runNextDueProfile();

        verify(recorder).recordFailure(run, "InfluxException");
        verify(recorder, never()).record(any(), any(), any());
    }

    @Test
    void doesNothingWhileNoProfileIsDue() {
        when(repository.startDueRun(NOW)).thenReturn(Optional.empty());

        worker.runNextDueProfile();

        verifyNoInteractions(connectors, recorder);
    }
}
