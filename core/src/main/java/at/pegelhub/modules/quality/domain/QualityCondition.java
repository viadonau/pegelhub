package at.pegelhub.modules.quality.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import static java.util.Objects.requireNonNull;

/**
 * A profile's current state, derived from its latest run. Monitoring reads it instead of individual runs, so a
 * persistent problem is one condition rather than one alert per run.
 *
 * @param since       when the state began, or null if there is no current evaluation
 * @param evaluatedAt when the latest run finished, or null if there is no current evaluation
 */
public record QualityCondition(State state, String summary, Instant since, Instant evaluatedAt) {

    /** By urgency, as in Checkmk: CRIT outranks UNKNOWN, which outranks WARN. */
    public enum State { OK, WARN, UNKNOWN, CRIT }

    public QualityCondition {
        requireNonNull(state);
        requireNonNull(summary);
    }

    /** The most urgent finding decides. Missing input therefore never hides a confirmed violation. */
    public static QualityCondition evaluated(List<Finding> findings, Instant at) {
        if (findings.isEmpty()) {
            return new QualityCondition(State.OK, "Keine Befunde", at, at);
        }

        // max returns the first of equally urgent findings.
        var cause = Collections.max(findings, Comparator.comparing(finding -> finding.rule().state()));
        var summary = cause.rule() + ": " + cause.message();
        if (findings.size() > 1) {
            summary += " (" + findings.size() + " Befunde)";
        }
        return new QualityCondition(cause.rule().state(), summary, at, at);
    }

    /** A failed run says nothing about the data. */
    public static QualityCondition failed(String error, Instant at) {
        return new QualityCondition(State.UNKNOWN, "Prüflauf fehlgeschlagen: " + error, at, at);
    }

    /** There is no current evaluation to report. */
    public static QualityCondition unknown(String summary) {
        return new QualityCondition(State.UNKNOWN, summary, null, null);
    }

    /** The condition as monitoring should see it at {@code now}: UNKNOWN once the evaluation is overdue. */
    public QualityCondition asOf(Instant now, Duration overdueAfter) {
        if (!overdue(now, overdueAfter)) {
            return this;
        }
        return new QualityCondition(State.UNKNOWN, "Prüfung überfällig, letzte Auswertung " + evaluatedAt,
                evaluatedAt.plus(overdueAfter), evaluatedAt);
    }

    public boolean overdue(Instant now, Duration overdueAfter) {
        return now.isAfter(evaluatedAt.plus(overdueAfter));
    }

    /** When the condition ends if it is closed at {@code now}. A gap in evaluation does not count as covered. */
    public Instant endAt(Instant now, Duration overdueAfter) {
        return overdue(now, overdueAfter) ? evaluatedAt : now;
    }
}
