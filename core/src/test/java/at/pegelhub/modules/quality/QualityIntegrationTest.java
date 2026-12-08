package at.pegelhub.modules.quality;

import at.pegelhub.connector.domain.ConnectorId;
import at.pegelhub.measurement.application.InternalConnectorService;
import at.pegelhub.measurement.application.MeasurementListQuery;
import at.pegelhub.measurement.application.MeasurementOrder;
import at.pegelhub.measurement.application.MeasurementReadRow;
import at.pegelhub.measurement.application.MeasurementWindow;
import at.pegelhub.measurement.domain.Measurement;
import at.pegelhub.measurement.persistence.MeasurementRepository;
import at.pegelhub.modules.quality.application.QualityProperties;
import at.pegelhub.modules.quality.application.QualityRunRecorder;
import at.pegelhub.modules.quality.application.QualityService;
import at.pegelhub.modules.quality.application.QualityWorker;
import at.pegelhub.modules.quality.domain.ConditionPeriod;
import at.pegelhub.modules.quality.domain.Finding;
import at.pegelhub.modules.quality.domain.ProfileConfig;
import at.pegelhub.modules.quality.domain.QualityCondition.State;
import at.pegelhub.modules.quality.domain.QualityDefinition;
import at.pegelhub.modules.quality.domain.QualityEvaluator;
import at.pegelhub.modules.quality.domain.QualityProfile;
import at.pegelhub.modules.quality.domain.QualityRules;
import at.pegelhub.modules.quality.domain.QualityRun;
import at.pegelhub.modules.quality.domain.StartedRun;
import at.pegelhub.modules.quality.persistence.QualityRepository;
import at.pegelhub.shared.error.MetadataConflictException;
import at.pegelhub.shared.metadata.MetadataStatus;
import at.pegelhub.testsupport.FullStackIntegrationTestBase;
import at.pegelhub.timeseries.application.TimeSeriesService;
import at.pegelhub.timeseries.application.UpdateTimeSeriesCommand;
import at.pegelhub.timeseries.domain.MeasurementRepresentation;
import at.pegelhub.timeseries.domain.SourceAssignment;
import at.pegelhub.timeseries.domain.TimeSeriesId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class QualityIntegrationTest extends FullStackIntegrationTestBase {

    private static final QualityEvaluator.Result PASSED = new QualityEvaluator.Result(List.of(), null);

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    QualityService quality;

    @Autowired
    QualityRunRecorder recorder;

    @Autowired
    QualityRepository repository;

    @Autowired
    QualityProperties properties;

    @Autowired
    InternalConnectorService internal;

    @Autowired
    MeasurementRepository measurements;

    @Autowired
    TimeSeriesService timeSeries;

    @Autowired
    PlatformTransactionManager transactions;

    @Autowired
    ApplicationContext context;

    @Autowired
    Clock clock;

    @LocalManagementPort
    int managementPort;

    private UUID station;
    private ConnectorId connector;

    @BeforeEach
    void catalog() {
        var owner = UUID.randomUUID();
        station = UUID.randomUUID();
        connector = new ConnectorId(UUID.randomUUID());

        jdbc.update("insert into station_owner(id, name) values (?, 'Owner')", owner);
        jdbc.update("insert into station(id, owner_id, name, water_body) values (?, ?, 'Station', 'Danube')",
                station, owner);
        jdbc.update("insert into connector(id, name, type) values (?, 'Connector', 'other')", connector.value());
    }

    // Runs

    @Test
    void aDueProfileIsEvaluatedItsOutputWrittenAndItsRunSaved() {
        var input = measuredSeries();
        var output = emptySeries();
        var profile = create("Donau", input, output);
        var observedAt = clock.instant().minusSeconds(60).truncatedTo(ChronoUnit.MILLIS);
        measurements.storeMeasurements(List.of(new Measurement(input, observedAt, observedAt, 8, connector)));

        repository.requestRun(profile.id(), clock.instant());
        new QualityWorker(repository, recorder, internal, properties, clock).runNextDueProfile();

        assertThat(quality.runs(null, 0, 10).items()).singleElement().satisfies(run -> {
            assertThat(run.profileName()).isEqualTo("Donau");
            assertThat(run.definition()).isEqualTo(profile.configuration().definition());
            assertThat(run.state()).isEqualTo(QualityRun.State.PASSED);
            assertThat(run.outputState()).isEqualTo(QualityRun.OutputState.WRITTEN);
        });
        assertThat(quality.profile(profile.id()).condition().state()).isEqualTo(State.OK);
        assertThat(quality.profile(profile.id()).nextRunAt()).isAfter(clock.instant());
        assertThat(stored(output)).containsExactly(
                new MeasurementReadRow(observedAt, 8, new ConnectorId(profile.id())));
    }

    @Test
    void aRunItsFindingsAndTheConditionAreSavedTogetherOrNotAtAll() {
        var profile = create("Atomic", measuredSeries(), null);
        var run = start(profile);

        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            recorder.record(run, violated(profile), null);
            throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(quality.runs(null, 0, 10).total()).isZero();
        assertThat(quality.profile(profile.id()).condition()).isNull();

        recorder.record(run, violated(profile), null);
        var saved = quality.runs(profile.id(), 0, 10).items().getFirst();
        assertThat(saved.state()).isEqualTo(QualityRun.State.FINDINGS);
        assertThat(quality.findings(saved.id(), 0, 10).items()).isEqualTo(violated(profile).findings());
        assertThat(quality.profile(profile.id()).condition().summary())
                .isEqualTo("RANGE: Messwert außerhalb des Bereichs");
    }

    @Test
    void everyRuleInputOrderAndKindOfEvidenceIsStoredUnchanged() {
        var first = measuredSeries().value();
        var second = measuredSeries().value();
        var definition = new QualityDefinition(List.of(second, first),
                new QualityRules(new QualityRules.Range(-1.5, 10), 0.5, 600, 2.0), 1200, 60, emptySeries().value());
        var profile = quality.create(new ProfileConfig("Complete", true, definition));
        var findings = List.of(
                new Finding(Finding.Rule.JUMP, List.of(second), Instant.parse("2026-11-28T10:00:00Z"),
                        "Sprung", Map.of("previous", 1.0, "value", 3.0)),
                new Finding(Finding.Rule.DEVIATION, List.of(second, first), Instant.parse("2026-11-28T10:01:00Z"),
                        "Abweichung", Map.of("min", 1.0, "max", 4.0)),
                new Finding(Finding.Rule.DATA, List.of(first), null, "Keine Messwerte", Map.of()));

        recorder.record(start(profile), new QualityEvaluator.Result(findings, null), null);

        var run = quality.runs(profile.id(), 0, 1).items().getFirst();
        assertThat(quality.profile(profile.id()).configuration().definition()).isEqualTo(definition);
        assertThat(run.definition()).isEqualTo(definition);
        assertThat(quality.findings(run.id(), 0, 10).items()).isEqualTo(findings);
    }

    @Test
    void storedFindingsAreLimitedButAllAreCounted() {
        var profile = create("Stuck", measuredSeries(), null);

        var findings = Collections.nCopies(150, rangeFinding(profile));
        recorder.record(start(profile), new QualityEvaluator.Result(findings, null), null);

        var run = quality.runs(profile.id(), 0, 10).items().getFirst();
        assertThat(run.findingCount()).isEqualTo(150);
        assertThat(quality.findings(run.id(), 0, 200).total()).isEqualTo(100);
        assertThat(quality.profile(profile.id()).condition().summary()).endsWith("(150 Befunde)");
    }

    @Test
    void aFailedRunOrOutputKeepsItsReason() {
        var profile = create("Errors", measuredSeries(), emptySeries());

        recorder.recordFailure(start(profile), "InfluxException");
        assertThat(quality.runs(null, 0, 1).items().getFirst()).satisfies(run -> {
            assertThat(run.state()).isEqualTo(QualityRun.State.ERROR);
            assertThat(run.error()).isEqualTo("InfluxException");
        });
        assertThat(quality.profile(profile.id()).condition().state()).isEqualTo(State.UNKNOWN);

        var passed = new QualityEvaluator.Result(List.of(), new QualityEvaluator.Output(clock.instant(), 1));
        recorder.record(start(profile), passed, "Output series has another source");
        assertThat(quality.runs(null, 0, 1).items().getFirst()).satisfies(run -> {
            assertThat(run.state()).isEqualTo(QualityRun.State.PASSED);
            assertThat(run.outputState()).isEqualTo(QualityRun.OutputState.FAILED);
            assertThat(run.error()).isEqualTo("Output series has another source");
        });
    }

    @Test
    void anEditDuringARunKeepsThatRunAsHistoryOnly() {
        var profile = create("Edited", measuredSeries(), null);
        var run = start(profile);

        quality.update(profile.id(), redefined(profile));
        recorder.record(run, violated(profile), null);

        assertThat(quality.runs(profile.id(), 0, 10).items()).singleElement()
                .satisfies(saved -> assertThat(saved.definition()).isEqualTo(run.definition()));
        assertThat(quality.profile(profile.id()).condition()).isNull();
    }

    @Test
    void thereIsNoWorkerWhileExecutionIsSwitchedOff() {
        assertThat(context.getBeanProvider(QualityWorker.class).getIfAvailable()).isNull();
    }

    // Schedule

    @Test
    void missedRunsAreNotMadeUpFor() {
        var profile = create("Late", measuredSeries(), null);
        var late = clock.instant().plusSeconds(600);

        assertThat(repository.startDueRun(late)).isPresent();
        assertThat(repository.startDueRun(late)).isEmpty();
        assertThat(quality.profile(profile.id()).nextRunAt())
                .isCloseTo(late.plusSeconds(60), within(1, ChronoUnit.MILLIS));
    }

    @Test
    void aRunRequestedDuringARunStartsRightAfterIt() {
        var profile = create("Requested", measuredSeries(), null);
        start(profile);

        repository.requestRun(profile.id(), clock.instant());

        assertThat(repository.startDueRun(clock.instant())).isPresent();
    }

    @Test
    void anEditKeepsTheScheduleUnlessItEnablesTheProfileOrChangesItsInterval() {
        var profile = create("Scheduled", measuredSeries(), null);
        repository.requestRun(profile.id(), clock.instant());
        var requested = quality.profile(profile.id()).nextRunAt();

        quality.update(profile.id(), redefined(profile));
        assertThat(quality.profile(profile.id()).nextRunAt()).isEqualTo(requested);

        var definition = profile.configuration().definition();
        quality.update(profile.id(), new ProfileConfig("Scheduled", true, new QualityDefinition(
                definition.inputs(), definition.rules(), 1200, 600, null)));
        assertThat(quality.profile(profile.id()).nextRunAt()).isAfter(clock.instant().plusSeconds(500));

        quality.update(profile.id(), disabled(profile));
        assertThat(quality.profile(profile.id()).nextRunAt()).isNull();
    }

    @Test
    void aProfileCanBeDisabledAfterAnInputBecameInactive() {
        var profile = create("Inactive input", measuredSeries(), null);
        jdbc.update("update station set status = 'inactive' where id = ?", station);

        quality.update(profile.id(), disabled(profile));

        assertThat(quality.profile(profile.id()).configuration().enabled()).isFalse();
        assertThatThrownBy(() -> quality.update(profile.id(), profile.configuration()))
                .isInstanceOf(MetadataConflictException.class);
    }

    // Conditions

    @Test
    void aConditionPeriodLastsWhileItsStateHolds() {
        var profile = create("Periods", measuredSeries(), null);

        recorder.record(start(profile), violated(profile), null);
        var since = quality.profile(profile.id()).condition().since();
        recorder.record(start(profile), violated(profile), null);
        assertThat(quality.profile(profile.id()).condition().since()).isEqualTo(since);

        recorder.record(start(profile), PASSED, null);
        var history = quality.conditionHistory(profile.id(), 0, 10).items();
        assertThat(history).extracting(ConditionPeriod::state).containsExactly(State.OK, State.CRIT);
        assertThat(history.get(0).until()).isNull();
        assertThat(history.get(1).since()).isEqualTo(since);
        assertThat(history.get(1).until()).isEqualTo(history.get(0).since());
    }

    @Test
    void aGapInEvaluationEndsAPeriodAtItsLastEvaluation() {
        var profile = create("Gap", measuredSeries(), null);
        recorder.record(start(profile), PASSED, null);
        jdbc.update("""
                update quality_condition_period set started_at = started_at - interval '1 hour',
                    evaluated_at = evaluated_at - interval '1 hour'
                """);
        var lastEvaluation = quality.profile(profile.id()).condition().evaluatedAt();

        recorder.record(start(profile), PASSED, null);

        var history = quality.conditionHistory(profile.id(), 0, 10).items();
        assertThat(history).extracting(ConditionPeriod::state).containsExactly(State.OK, State.OK);
        assertThat(history.get(1).until()).isEqualTo(lastEvaluation);
    }

    @Test
    void aNewDefinitionOrDisablingEndsTheConditionButRenamingDoesNot() {
        var profile = create("Original", measuredSeries(), null);
        recorder.record(start(profile), PASSED, null);

        quality.update(profile.id(), new ProfileConfig("Renamed", true, profile.configuration().definition()));
        assertThat(quality.profile(profile.id()).condition()).isNotNull();
        assertThat(quality.runs(profile.id(), 0, 10).items().getFirst().profileName()).isEqualTo("Renamed");

        quality.update(profile.id(), redefined(profile));
        assertThat(quality.profile(profile.id()).condition()).isNull();

        quality.update(profile.id(), profile.configuration());
        recorder.record(start(profile), PASSED, null);
        quality.update(profile.id(), disabled(profile));
        assertThat(quality.profile(profile.id()).condition()).isNull();
        assertThat(quality.conditionHistory(null, 0, 10).items()).hasSize(2)
                .allSatisfy(period -> assertThat(period.until()).isNotNull());
    }

    @Test
    void expiredRunsAndClosedPeriodsAreDeletedButAnOpenPeriodIsKept() {
        var profile = create("Retention", measuredSeries(), null);
        recorder.record(start(profile), violated(profile), null);
        var later = clock.instant().plusSeconds(60);

        repository.deleteRuns(later);
        repository.deleteConditionPeriods(later);
        assertThat(quality.runs(null, 0, 10).total()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from quality_finding", Long.class)).isZero();
        assertThat(quality.profile(profile.id()).condition()).isNotNull();

        quality.update(profile.id(), disabled(profile));
        repository.deleteConditionPeriods(later);
        assertThat(quality.conditionHistory(null, 0, 10).total()).isZero();
    }

    // Derived output

    @Test
    void eachProfileWritesAsItsOwnInternalConnector() {
        var input = measuredSeries();
        var output = emptySeries();
        var profile = create("Owner", input, output);
        var writer = new ConnectorId(profile.id());

        assertThat(jdbc.queryForMap("select type, keycloak_client_id from connector where id = ?", profile.id()))
                .containsEntry("type", "internal").containsEntry("keycloak_client_id", null);
        assertThat(timeSeries.get(output).sourceAssignment())
                .isEqualTo(new SourceAssignment(writer, MeasurementRepresentation.CANONICAL));

        assertThatThrownBy(() -> create("Competitor", input, output)).isInstanceOf(MetadataConflictException.class);
        assertThatThrownBy(() -> internal.writeOutput(writer, input, clock.instant(), 1))
                .isInstanceOf(MetadataConflictException.class);
    }

    @Test
    void anOutputCanBeReleasedAndTakenAgainButNotFromAnotherSource() {
        var input = measuredSeries();
        var output = emptySeries();
        var profile = create("Paused", input, output);
        internal.writeOutput(new ConnectorId(profile.id()), output, clock.instant(), 1);

        quality.update(profile.id(), config("Paused", input, null));
        assertThat(timeSeries.get(output).sourceAssignment()).isNull();

        quality.update(profile.id(), config("Paused", input, output));
        assertThat(timeSeries.get(output).sourceConnectorId().value()).isEqualTo(profile.id());

        var formerlyMeasured = measuredSeries();
        measurements.storeMeasurements(List.of(
                new Measurement(formerlyMeasured, clock.instant(), clock.instant(), 1, connector)));
        timeSeries.update(formerlyMeasured, new UpdateTimeSeriesCommand(MetadataStatus.ACTIVE, null));
        assertThatThrownBy(() -> create("Successor", input, formerlyMeasured))
                .isInstanceOf(MetadataConflictException.class)
                .hasMessage("Output series contains another source's measurements");
    }

    @Test
    void inputsMeasureOnePropertyAndAreEvaluatedInItsCanonicalUnit() {
        var litres = measuredSeries();
        var canonical = measuredSeries();
        var output = emptySeries();
        assertThat(jdbc.update("update time_series set observed_property = 'discharge' where id in (?, ?)",
                litres.value(), output.value())).isEqualTo(2);

        var definition = new QualityDefinition(
                List.of(litres.value(), canonical.value()), QualityRules.NONE, 1200, 60, output.value());
        assertThatIllegalArgumentException().isThrownBy(
                () -> quality.create(new ProfileConfig("Mixed", true, definition)));

        jdbc.update("update time_series set observed_property = 'discharge' where id = ?", canonical.value());
        timeSeries.update(litres, new UpdateTimeSeriesCommand(
                MetadataStatus.ACTIVE, new SourceAssignment(connector, MeasurementRepresentation.LITRES_PER_SECOND)));
        quality.create(new ProfileConfig("Discharge", true, definition));
        var observedAt = clock.instant().minusSeconds(60).truncatedTo(ChronoUnit.MILLIS);
        measurements.storeMeasurements(List.of(
                new Measurement(litres, observedAt, observedAt, 1.25, connector),
                new Measurement(canonical, observedAt, observedAt, 1.75, connector)));

        var window = internal.readWindow(List.of(litres, canonical),
                new MeasurementWindow(observedAt, observedAt.plusSeconds(1), null), 10);
        assertThat(QualityEvaluator.evaluate(definition, window).output())
                .isEqualTo(new QualityEvaluator.Output(observedAt, 1.5));
    }

    // Status contract

    @Test
    void theStatusContractNeedsNoCredentialsWhileOtherActuatorEndpointsStayProtected() {
        var profile = create("O'Brien \"Donau\"", measuredSeries(), null);
        var actuator = "http://localhost:" + managementPort + "/actuator/";

        assertThat(rest.getForEntity(actuator + "pegelhub", String.class).getBody()).contains(
                "\"contract\":\"pegelhub-status/1\"", "\"source\":\"core\"",
                "\"id\":\"qa/" + profile.id() + "\"", "\"state\":\"UNKNOWN\"");
        // Execution is switched off in tests, which reads as UNKNOWN rather than silence.
        assertThat(rest.getForEntity(actuator + "pegelhub/checkmk", String.class).getBody()).isEqualTo("""
                0 "PegelHub QA" - 1 QA-Profile überwacht
                3 "PegelHub QA %s" - O'Brien "Donau": QA-Ausführung deaktiviert
                """.formatted(profile.id()));
        assertThat(rest.getForEntity(actuator + "pegelhub/other", String.class).getStatusCode().value())
                .isEqualTo(404);
        assertThat(rest.getForEntity(actuator + "env", String.class).getStatusCode().value()).isEqualTo(401);
    }

    private QualityProfile create(String name, TimeSeriesId input, TimeSeriesId output) {
        return quality.create(config(name, input, output));
    }

    private static ProfileConfig config(String name, TimeSeriesId input, TimeSeriesId output) {
        return new ProfileConfig(name, true, new QualityDefinition(
                List.of(input.value()), QualityRules.NONE, 1200, 60, output == null ? null : output.value()));
    }

    private static ProfileConfig disabled(QualityProfile profile) {
        return new ProfileConfig(profile.configuration().name(), false, profile.configuration().definition());
    }

    private static ProfileConfig redefined(QualityProfile profile) {
        var definition = profile.configuration().definition();
        return new ProfileConfig(profile.configuration().name(), true, new QualityDefinition(
                definition.inputs(), new QualityRules(new QualityRules.Range(0, 10), null, null, null),
                definition.lookbackSeconds(), definition.intervalSeconds(), definition.output()));
    }

    private StartedRun start(QualityProfile profile) {
        repository.requestRun(profile.id(), clock.instant());
        return repository.startDueRun(clock.instant()).orElseThrow();
    }

    private static QualityEvaluator.Result violated(QualityProfile profile) {
        return new QualityEvaluator.Result(List.of(rangeFinding(profile)), null);
    }

    /** A finding references a real series: its first input. */
    private static Finding rangeFinding(QualityProfile profile) {
        var input = profile.configuration().definition().inputs().getFirst();
        return new Finding(Finding.Rule.RANGE, List.of(input), Instant.parse("2026-11-28T10:00:00Z"),
                "Messwert außerhalb des Bereichs", Map.of("value", 100.0));
    }

    private TimeSeriesId measuredSeries() {
        return series(connector.value());
    }

    private TimeSeriesId emptySeries() {
        return series(null);
    }

    private TimeSeriesId series(UUID source) {
        var point = UUID.randomUUID();
        var id = UUID.randomUUID();
        jdbc.update("insert into measuring_point(id, station_id, name) values (?, ?, ?)",
                point, station, point.toString());
        jdbc.update("""
                insert into time_series(id, measuring_point_id, observed_property,
                    source_connector_id, source_representation)
                values (?, ?, 'water-level', ?, ?)
                """, id, point, source, source == null ? null : "canonical");
        return new TimeSeriesId(id);
    }

    private List<MeasurementReadRow> stored(TimeSeriesId series) {
        var window = new MeasurementWindow(clock.instant().minusSeconds(3600), clock.instant().plusSeconds(60), null);
        return measurements.listMeasurements(
                new MeasurementListQuery(series, window, MeasurementOrder.ASC, 100)).measurements();
    }
}
