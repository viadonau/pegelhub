package at.pegelhub.modules.quality.domain;

import at.pegelhub.connector.domain.ConnectorId;
import at.pegelhub.measurement.application.MeasurementReadRow;
import at.pegelhub.modules.quality.domain.Finding.Rule;
import at.pegelhub.timeseries.domain.TimeSeriesId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class QualityEvaluatorTest {

    private static final Instant T0 = Instant.parse("2026-09-13T08:00:00Z");

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final ConnectorId connector = new ConnectorId(UUID.randomUUID());

    @Test
    void everyValueOutsideTheInclusiveRangeIsReported() {
        var rules = new QualityRules(new QualityRules.Range(0, 10), null, null, null);

        var result = evaluate(rules, Map.of(a, List.of(row(0, 0), row(60, 10), row(120, 11), row(180, -1))));

        assertThat(result.findings()).extracting(Finding::rule).containsExactly(Rule.RANGE, Rule.RANGE);
        assertThat(result.findings()).extracting(Finding::observedAt)
                .containsExactly(T0.plusSeconds(120), T0.plusSeconds(180));
        assertThat(result.findings().getFirst().evidence())
                .isEqualTo(Map.of("value", 11.0, "min", 0.0, "max", 10.0));
    }

    @Test
    void onlyTheFirstJumpOfAnInputIsReported() {
        var rules = new QualityRules(null, 5.0, null, null);

        var result = evaluate(rules, Map.of(a, List.of(row(0, 0), row(60, 5), row(120, 20), row(180, 0))));

        assertThat(result.findings()).singleElement().satisfies(finding -> {
            assertThat(finding.rule()).isEqualTo(Rule.JUMP);
            assertThat(finding.observedAt()).isEqualTo(T0.plusSeconds(120));
            assertThat(finding.evidence()).isEqualTo(Map.of("previous", 5.0, "value", 20.0));
        });
    }

    @Test
    void onlyTheStableStretchUpToTheLatestValueCountsAsFrozen() {
        var rules = new QualityRules(null, null, 60, null);

        var frozen = evaluate(rules, Map.of(a, List.of(row(0, 9), row(60, 1), row(120, 1.0005))));
        assertThat(frozen.findings()).extracting(Finding::rule).containsExactly(Rule.FROZEN);

        var moving = evaluate(rules, Map.of(a, List.of(row(0, 1), row(60, 1), row(120, 9))));
        assertThat(moving.findings()).isEmpty();
    }

    @Test
    void deviationComparesInputsOnlyAtEqualTimes() {
        var rules = new QualityRules(null, null, null, 5.0);

        var result = evaluate(rules, Map.of(
                a, List.of(row(0, 1), row(60, 1)),
                b, List.of(row(1, 100), row(60, 10))));

        assertThat(result.findings()).singleElement().satisfies(finding -> {
            assertThat(finding.rule()).isEqualTo(Rule.DEVIATION);
            assertThat(finding.observedAt()).isEqualTo(T0.plusSeconds(60));
            assertThat(finding.timeSeriesIds()).containsExactlyInAnyOrder(a, b);
        });
    }

    @Test
    void deviationWithoutAnyCommonTimeIsMissingDataRatherThanAgreement() {
        var rules = new QualityRules(null, null, null, 5.0);

        var apart = evaluate(rules, Map.of(a, List.of(row(0, 1)), b, List.of(row(3, 100))));
        assertThat(apart.findings()).extracting(Finding::rule).containsExactly(Rule.DATA);

        var alone = evaluate(rules, Map.of(a, List.of(row(0, 1))));
        assertThat(alone.findings()).extracting(Finding::rule).containsExactly(Rule.DATA);
    }

    @Test
    void anInputWithoutValuesIsReportedWhileTheOthersAreChecked() {
        var rules = new QualityRules(new QualityRules.Range(0, 10), null, null, null);

        var result = evaluate(rules, Map.of(a, List.of(), b, List.of(row(0, 11))));

        assertThat(result.findings()).extracting(Finding::rule).containsExactly(Rule.DATA, Rule.RANGE);
        assertThat(result.findings()).extracting(Finding::timeSeriesIds).containsExactly(List.of(a), List.of(b));
    }

    @Test
    void equalValuesFromTwoWritersCountOnceButDifferentOnesAreAmbiguous() {
        var otherWriter = new ConnectorId(UUID.randomUUID());
        var same = new MeasurementReadRow(T0, 10, otherWriter);
        var contradicting = new MeasurementReadRow(T0, 90, otherWriter);

        var equal = evaluate(QualityRules.NONE, Map.of(a, List.of(row(0, 10), same)));
        assertThat(equal.findings()).isEmpty();
        assertThat(equal.output().value()).isEqualTo(10);

        var different = evaluate(QualityRules.NONE, Map.of(a, List.of(row(0, 10), contradicting)));
        assertThat(different.output()).isNull();
        assertThat(different.findings()).singleElement().satisfies(finding -> {
            assertThat(finding.rule()).isEqualTo(Rule.DATA);
            assertThat(finding.observedAt()).isEqualTo(T0);
        });
    }

    @Test
    void theOutputIsTheMeanOfTheLatestValuesAtTheirCommonTime() {
        var result = evaluate(QualityRules.NONE, Map.of(
                a, List.of(row(0, 100), row(60, 4)),
                b, List.of(row(60, 8))));

        assertThat(result.output()).isEqualTo(new QualityEvaluator.Output(T0.plusSeconds(60), 6));
    }

    @Test
    void thereIsNoOutputWithoutACommonLatestTimeOrWithAnyFinding() {
        // The earlier common time is not used instead.
        var apart = evaluate(QualityRules.NONE, Map.of(
                a, List.of(row(0, 4), row(60, 6)),
                b, List.of(row(0, 8))));
        assertThat(apart.findings()).isEmpty();
        assertThat(apart.output()).isNull();

        var rules = new QualityRules(new QualityRules.Range(0, 5), null, null, null);
        assertThat(evaluate(rules, Map.of(a, List.of(row(0, 6)))).output()).isNull();
    }

    @Test
    void valuesNeedNoParticularOrder() {
        var rules = new QualityRules(null, 5.0, null, null);

        var result = evaluate(rules, Map.of(a, List.of(row(120, 4), row(0, 0), row(60, 2))));

        assertThat(result.findings()).isEmpty();
        assertThat(result.output()).isEqualTo(new QualityEvaluator.Output(T0.plusSeconds(120), 4));
    }

    private QualityEvaluator.Result evaluate(QualityRules rules, Map<UUID, List<MeasurementReadRow>> rows) {
        var inputs = rows.size() == 1 ? List.of(a) : List.of(a, b);
        var definition = new QualityDefinition(inputs, rules, 1200, 60, UUID.randomUUID());
        var window = rows.entrySet().stream().collect(Collectors.toMap(
                entry -> new TimeSeriesId(entry.getKey()), Map.Entry::getValue));
        return QualityEvaluator.evaluate(definition, window);
    }

    private MeasurementReadRow row(long seconds, double value) {
        return new MeasurementReadRow(T0.plusSeconds(seconds), value, connector);
    }
}
