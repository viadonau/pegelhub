package at.pegelhub.modules.quality.domain;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What a profile evaluates and how often. Each run keeps a copy, so its findings can always be read against
 * the thresholds that produced them.
 *
 * @param output the derived series, or null
 */
public record QualityDefinition(
        List<UUID> inputs,
        QualityRules rules,
        int lookbackSeconds,
        int intervalSeconds,
        UUID output) {

    private static final int MAX_INPUTS = 100;
    private static final int MAX_LOOKBACK_SECONDS = 7 * 24 * 60 * 60;
    private static final int MAX_INTERVAL_SECONDS = 24 * 60 * 60;

    /** Time for one worker to get through the runs of other profiles. */
    private static final Duration OVERDUE_GRACE = Duration.ofMinutes(2);

    public QualityDefinition {
        inputs = List.copyOf(inputs);
        if (inputs.isEmpty() || inputs.size() > MAX_INPUTS || Set.copyOf(inputs).size() != inputs.size()) {
            throw new IllegalArgumentException("A profile needs 1 to 100 distinct inputs");
        }
        if (output != null && inputs.contains(output)) {
            throw new IllegalArgumentException("Output cannot be an input");
        }

        if (lookbackSeconds < 1 || lookbackSeconds > MAX_LOOKBACK_SECONDS) {
            throw new IllegalArgumentException("Lookback must be 1 second to 7 days");
        }
        if (intervalSeconds < 1 || intervalSeconds > MAX_INTERVAL_SECONDS) {
            throw new IllegalArgumentException("Interval must be 1 second to 1 day");
        }

        rules = rules == null ? QualityRules.NONE : rules;
        // A half-open window never holds two values that span its full duration.
        if (rules.frozenSeconds() != null && rules.frozenSeconds() >= lookbackSeconds) {
            throw new IllegalArgumentException("Frozen duration must be shorter than the lookback");
        }
    }

    /** How long an evaluation counts as current: three intervals plus some grace. */
    public Duration overdueAfter() {
        return Duration.ofSeconds(3L * intervalSeconds).plus(OVERDUE_GRACE);
    }
}
