package at.pegelhub.modules.quality.application;

import at.pegelhub.connector.domain.ConnectorId;
import at.pegelhub.measurement.application.InternalConnectorService;
import at.pegelhub.measurement.application.MeasurementReadRow;
import at.pegelhub.measurement.application.MeasurementWindow;
import at.pegelhub.modules.quality.domain.QualityEvaluator;
import at.pegelhub.modules.quality.domain.StartedRun;
import at.pegelhub.modules.quality.persistence.QualityRepository;
import at.pegelhub.shared.error.MetadataConflictException;
import at.pegelhub.shared.error.NotFoundException;
import at.pegelhub.timeseries.domain.TimeSeriesId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static java.util.Objects.requireNonNull;

/**
 * Runs due profiles, one at a time. Enable QA on only one Core per database, because nothing coordinates
 * several workers. Deliberately not transactional: measurements are read and written outside PostgreSQL
 * transactions. If a tick fails, Spring logs it and continues with the next one.
 */
@Component
@ConditionalOnProperty(prefix = "pegelhub.quality", name = "enabled", havingValue = "true")
public class QualityWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(QualityWorker.class);

    private static final int MAX_POINTS_PER_RUN = 100_000;

    private final QualityRepository repository;
    private final QualityRunRecorder recorder;
    private final InternalConnectorService connectors;
    private final QualityProperties properties;
    private final Clock clock;

    public QualityWorker(
            QualityRepository repository,
            QualityRunRecorder recorder,
            InternalConnectorService connectors,
            QualityProperties properties,
            Clock clock) {
        this.repository = requireNonNull(repository);
        this.recorder = requireNonNull(recorder);
        this.connectors = requireNonNull(connectors);
        this.properties = requireNonNull(properties);
        this.clock = requireNonNull(clock);
    }

    @Scheduled(fixedDelay = 250)
    public void runNextDueProfile() {
        repository.startDueRun(clock.instant()).ifPresent(this::execute);
    }

    private void execute(StartedRun run) {
        QualityEvaluator.Result result;
        try {
            result = QualityEvaluator.evaluate(run.definition(), readWindow(run));
        } catch (RuntimeException exception) {
            LOGGER.warn("QA run of profile {} failed: {}", run.profileId(), exception.toString());
            recorder.recordFailure(run, reason(exception));
            return;
        }

        // Saving comes last, so a saved run is final. If it fails, the next run just writes the output again.
        var outputError = result.output() == null ? null : writeOutput(run, result.output());
        recorder.record(run, result, outputError);
    }

    private Map<TimeSeriesId, List<MeasurementReadRow>> readWindow(StartedRun run) {
        var inputs = run.definition().inputs().stream().map(TimeSeriesId::new).toList();
        var from = run.startedAt().minusSeconds(run.definition().lookbackSeconds());
        return connectors.readWindow(inputs, new MeasurementWindow(from, run.startedAt(), null), MAX_POINTS_PER_RUN);
    }

    /** Returns why the output could not be written, or null if it was. */
    private String writeOutput(StartedRun run, QualityEvaluator.Output output) {
        try {
            connectors.writeOutput(
                    new ConnectorId(run.profileId()),
                    new TimeSeriesId(run.definition().output()),
                    output.observedAt(),
                    output.value());
            return null;
        } catch (RuntimeException exception) {
            LOGGER.warn("QA output of profile {} failed: {}", run.profileId(), exception.toString());
            return reason(exception);
        }
    }

    /** Core's own messages explain the failure; other messages could reveal connection details. */
    private static String reason(RuntimeException exception) {
        return switch (exception) {
            case MetadataConflictException conflict -> conflict.getMessage();
            case NotFoundException notFound -> notFound.getMessage();
            case IllegalArgumentException invalid -> invalid.getMessage();
            default -> exception.getClass().getSimpleName();
        };
    }

    @Scheduled(initialDelay = 2, fixedDelay = 24 * 60, timeUnit = TimeUnit.MINUTES)
    public void deleteExpired() {
        var now = clock.instant();
        repository.deleteRuns(now.minus(properties.runRetentionDays(), ChronoUnit.DAYS));
        repository.deleteConditionPeriods(now.minus(properties.conditionRetentionDays(), ChronoUnit.DAYS));
    }
}
