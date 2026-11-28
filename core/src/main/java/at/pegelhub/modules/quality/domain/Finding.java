package at.pegelhub.modules.quality.domain;

import at.pegelhub.modules.quality.domain.QualityCondition.State;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Evidence that one rule was violated in a run. It never replaces or corrects a measurement.
 *
 * @param observedAt the violating observation, or null if there is none
 */
public record Finding(
        Rule rule,
        List<UUID> timeSeriesIds,
        Instant observedAt,
        String message,
        Map<String, Double> evidence) {

    /** The condition each rule leads to comes from the original student implementation. */
    public enum Rule {
        RANGE(State.CRIT),
        JUMP(State.CRIT),
        DEVIATION(State.CRIT),
        /** Not configurable: an input has no values, contradicting values or none to compare. */
        DATA(State.UNKNOWN),
        FROZEN(State.WARN);

        private final State state;

        Rule(State state) {
            this.state = state;
        }

        public State state() {
            return state;
        }
    }

    public Finding {
        timeSeriesIds = List.copyOf(timeSeriesIds);
        evidence = Map.copyOf(evidence);
    }
}
