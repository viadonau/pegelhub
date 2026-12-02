package at.pegelhub.modules.quality.domain;

import at.pegelhub.measurement.application.MeasurementReadRow;
import at.pegelhub.modules.quality.domain.Finding.Rule;
import at.pegelhub.timeseries.domain.TimeSeriesId;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Checks a profile's rules against one window of measurements, without any I/O. The window must be complete:
 * rows alone cannot show that a read failed or was cut off.
 */
public final class QualityEvaluator {

    private static final double FROZEN_VALUE_TOLERANCE = 0.001;

    private QualityEvaluator() { }

    /** @param output the derived value to write, or null */
    public record Result(List<Finding> findings, Output output) {

        public Result {
            findings = List.copyOf(findings);
        }
    }

    public record Output(Instant observedAt, double value) { }

    public static Result evaluate(QualityDefinition definition, Map<TimeSeriesId, List<MeasurementReadRow>> window) {
        var findings = new ArrayList<Finding>();
        var valuesByInput = usableValues(definition.inputs(), window, findings);

        var rules = definition.rules();
        valuesByInput.forEach((input, values) -> {
            checkRange(input, values, rules.range(), findings);
            checkJump(input, values, rules.jumpThreshold(), findings);
            checkFrozen(input, values, rules.frozenSeconds(), findings);
        });
        checkDeviation(definition.inputs(), valuesByInput, rules.maxDeviation(), findings);

        boolean outputAllowed = definition.output() != null && findings.isEmpty();
        return new Result(findings, outputAllowed ? meanOfLatest(valuesByInput.values()) : null);
    }

    /** Values per input in time order. An input without usable values only leaves a DATA finding. */
    private static Map<UUID, NavigableMap<Instant, Double>> usableValues(
            List<UUID> inputs,
            Map<TimeSeriesId, List<MeasurementReadRow>> window,
            List<Finding> findings) {
        var result = new LinkedHashMap<UUID, NavigableMap<Instant, Double>>();

        for (var input : inputs) {
            var rows = window.getOrDefault(new TimeSeriesId(input), List.of());
            var ambiguousAt = firstContradiction(rows);

            if (rows.isEmpty()) {
                findings.add(new Finding(Rule.DATA, List.of(input), null,
                        "Keine Messwerte im Zeitfenster", Map.of()));
            } else if (ambiguousAt != null) {
                findings.add(new Finding(Rule.DATA, List.of(input), ambiguousAt,
                        "Widersprüchliche Messwerte zum selben Zeitpunkt", Map.of()));
            } else {
                var values = new TreeMap<Instant, Double>();
                rows.forEach(row -> values.put(row.observedAt(), row.value()));
                result.put(input, values);
            }
        }
        return result;
    }

    /**
     * Two writers can report the same time, for example around a connector handover. Equal values count once;
     * if they differ neither is trustworthy, and picking one would depend on storage order.
     */
    private static Instant firstContradiction(List<MeasurementReadRow> rows) {
        var values = new HashMap<Instant, Double>();
        for (var row : rows) {
            var other = values.putIfAbsent(row.observedAt(), row.value());
            if (other != null && other != row.value()) {
                return row.observedAt();
            }
        }
        return null;
    }

    /** Reports every value outside the inclusive range. */
    private static void checkRange(
            UUID input, NavigableMap<Instant, Double> values, QualityRules.Range range, List<Finding> findings) {
        if (range == null) {
            return;
        }

        values.forEach((time, value) -> {
            if (value < range.min() || value > range.max()) {
                findings.add(new Finding(Rule.RANGE, List.of(input), time, "Messwert außerhalb des Bereichs",
                        Map.of("value", value, "min", range.min(), "max", range.max())));
            }
        });
    }

    /** Reports the first step between neighbouring values; a spike would otherwise count twice. */
    private static void checkJump(
            UUID input, NavigableMap<Instant, Double> values, Double threshold, List<Finding> findings) {
        if (threshold == null) {
            return;
        }

        Double previous = null;
        for (var entry : values.entrySet()) {
            double value = entry.getValue();
            if (previous != null && Math.abs(value - previous) > threshold) {
                findings.add(new Finding(Rule.JUMP, List.of(input), entry.getKey(),
                        "Sprung zwischen aufeinanderfolgenden Messwerten",
                        Map.of("previous", previous, "value", value)));
                return;
            }
            previous = value;
        }
    }

    /** Only the stable stretch up to the latest value matters; an earlier plateau is over. */
    private static void checkFrozen(
            UUID input, NavigableMap<Instant, Double> values, Integer frozenSeconds, List<Finding> findings) {
        if (frozenSeconds == null) {
            return;
        }

        var latest = values.lastEntry();
        var stableSince = latest.getKey();
        for (var entry : values.descendingMap().entrySet()) {
            if (Math.abs(entry.getValue() - latest.getValue()) > FROZEN_VALUE_TOLERANCE) {
                break;
            }
            stableSince = entry.getKey();
        }

        if (Duration.between(stableSince, latest.getKey()).getSeconds() >= frozenSeconds) {
            findings.add(new Finding(Rule.FROZEN, List.of(input), latest.getKey(),
                    "Messwert bleibt unverändert", Map.of("value", latest.getValue())));
        }
    }

    /** Compares inputs wherever they have a value at exactly the same time. */
    private static void checkDeviation(
            List<UUID> inputs,
            Map<UUID, NavigableMap<Instant, Double>> valuesByInput,
            Double maxDeviation,
            List<Finding> findings) {
        if (maxDeviation == null) {
            return;
        }

        var valuesByTime = new TreeMap<Instant, Map<UUID, Double>>();
        valuesByInput.forEach((input, values) -> values.forEach((time, value) ->
                valuesByTime.computeIfAbsent(time, key -> new LinkedHashMap<>()).put(input, value)));
        valuesByTime.values().removeIf(values -> values.size() < 2);

        valuesByTime.forEach((time, values) -> {
            double min = Collections.min(values.values());
            double max = Collections.max(values.values());
            if (max - min > maxDeviation) {
                findings.add(new Finding(Rule.DEVIATION, List.copyOf(values.keySet()), time,
                        "Abweichung zwischen Zeitreihen", Map.of("min", min, "max", max)));
            }
        });

        // Independently sampled inputs may never share a time; silence must not read as agreement.
        if (valuesByTime.isEmpty() && valuesByInput.size() == inputs.size()) {
            findings.add(new Finding(Rule.DATA, inputs, null,
                    "Keine gleichzeitigen Messwerte für den Abweichungsvergleich", Map.of()));
        }
    }

    /** Null if the latest values differ in time; an earlier common time is never used instead. */
    private static Output meanOfLatest(Collection<NavigableMap<Instant, Double>> valuesByInput) {
        var latest = valuesByInput.stream().map(NavigableMap::lastEntry).toList();
        var observedAt = latest.getFirst().getKey();
        if (latest.stream().anyMatch(entry -> !entry.getKey().equals(observedAt))) {
            return null;
        }

        double mean = latest.stream().mapToDouble(Map.Entry::getValue).average().orElseThrow();
        return new Output(observedAt, mean);
    }
}
