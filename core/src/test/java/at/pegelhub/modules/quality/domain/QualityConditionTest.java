package at.pegelhub.modules.quality.domain;

import at.pegelhub.modules.quality.domain.Finding.Rule;
import at.pegelhub.modules.quality.domain.QualityCondition.State;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class QualityConditionTest {

    private static final Instant T0 = Instant.parse("2026-11-28T10:00:00Z");
    private static final Duration LIMIT = Duration.ofMinutes(5);

    @Test
    void theMostUrgentFindingDecidesAndExplainsTheCondition() {
        var frozen = finding(Rule.FROZEN, "Messwert bleibt unverändert");
        var missing = finding(Rule.DATA, "Keine Messwerte im Zeitfenster");
        var range = finding(Rule.RANGE, "Messwert außerhalb des Bereichs");
        var jump = finding(Rule.JUMP, "Sprung");

        assertCondition(List.of(), State.OK, "Keine Befunde");
        assertCondition(List.of(frozen), State.WARN, "FROZEN: Messwert bleibt unverändert");
        assertCondition(List.of(frozen, missing), State.UNKNOWN, "DATA: Keine Messwerte im Zeitfenster (2 Befunde)");
        // Missing input does not hide a confirmed violation.
        assertCondition(List.of(missing, range, jump), State.CRIT,
                "RANGE: Messwert außerhalb des Bereichs (3 Befunde)");
    }

    @Test
    void aFailedRunIsUnknownWithItsCause() {
        var condition = QualityCondition.failed("InfluxException", T0);

        assertThat(condition.state()).isEqualTo(State.UNKNOWN);
        assertThat(condition.summary()).isEqualTo("Prüflauf fehlgeschlagen: InfluxException");
    }

    @Test
    void anOverdueConditionIsUnknownFromTheMomentItBecameOverdue() {
        var condition = QualityCondition.evaluated(List.of(), T0);
        var due = T0.plus(LIMIT);

        assertThat(condition.asOf(due, LIMIT)).isEqualTo(condition);
        assertThat(condition.asOf(due.plusSeconds(1), LIMIT)).satisfies(overdue -> {
            assertThat(overdue.state()).isEqualTo(State.UNKNOWN);
            assertThat(overdue.since()).isEqualTo(due);
            assertThat(overdue.evaluatedAt()).isEqualTo(T0);
        });
    }

    @Test
    void aConditionClosedAfterAGapEndsAtItsLastEvaluation() {
        var condition = QualityCondition.evaluated(List.of(), T0);
        var soon = T0.plusSeconds(60);
        var afterGap = T0.plus(LIMIT).plusSeconds(1);

        assertThat(condition.endAt(soon, LIMIT)).isEqualTo(soon);
        assertThat(condition.endAt(afterGap, LIMIT)).isEqualTo(T0);
    }

    private static void assertCondition(List<Finding> findings, State state, String summary) {
        var condition = QualityCondition.evaluated(findings, T0);
        assertThat(condition.state()).isEqualTo(state);
        assertThat(condition.summary()).isEqualTo(summary);
    }

    private static Finding finding(Rule rule, String message) {
        return new Finding(rule, List.of(UUID.randomUUID()), null, message, Map.of());
    }
}
