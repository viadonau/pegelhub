package at.pegelhub.modules.quality.api;

import at.pegelhub.modules.quality.application.QualityService;
import at.pegelhub.modules.quality.domain.ProfileCondition;
import at.pegelhub.modules.quality.domain.QualityCondition;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.Selector;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.util.Objects.requireNonNull;

/**
 * The status contract {@value #CONTRACT}, read-only on the management port. It is the only extension point for
 * site monitoring; delivery, such as Checkmk, stays outside Core. Added fields keep the version, renamed or
 * removed ones need a new one.
 */
@Component
@Endpoint(id = "pegelhub")
public class QualityStatusEndpoint {

    static final String CONTRACT = "pegelhub-status/1";

    private final QualityService quality;
    private final Clock clock;

    public QualityStatusEndpoint(QualityService quality, Clock clock) {
        this.quality = requireNonNull(quality);
        this.clock = requireNonNull(clock);
    }

    @ReadOperation
    public Status status() {
        return new Status(CONTRACT, "core", clock.instant().toString(),
                quality.conditions().stream().map(Condition::of).toList());
    }

    /** Checkmk local-check lines; any other format is not found. */
    @ReadOperation(produces = "text/plain")
    public String status(@Selector String format) {
        if (!format.equals("checkmk")) {
            return null;
        }

        var conditions = quality.conditions();
        // This service always exists; the local check turns it CRIT when Core does not answer.
        var overview = "0 \"PegelHub QA\" - " + conditions.size() + " QA-Profile überwacht";
        return Stream.concat(Stream.of(overview), conditions.stream().map(QualityStatusEndpoint::checkmkLine))
                .collect(Collectors.joining("\n", "", "\n"));
    }

    /** The service name uses the profile ID, so renaming a profile keeps its service. */
    private static String checkmkLine(ProfileCondition profile) {
        var condition = profile.condition();
        return "%d \"PegelHub QA %s\" - %s: %s".formatted(
                checkmkState(condition.state()), profile.profileId(), profile.name(),
                condition.summary().replaceAll("\\R", " "));
    }

    private static int checkmkState(QualityCondition.State state) {
        return switch (state) {
            case OK -> 0;
            case WARN -> 1;
            case CRIT -> 2;
            case UNKNOWN -> 3;
        };
    }

    public record Status(String contract, String source, String generatedAt, List<Condition> conditions) { }

    /** Times are ISO-8601 strings, so the contract does not depend on serializer settings. */
    public record Condition(String id, String name, String state, String since, String evaluatedAt, String summary) {

        static Condition of(ProfileCondition profile) {
            var condition = profile.condition();
            return new Condition("qa/" + profile.profileId(), profile.name(), condition.state().name(),
                    text(condition.since()), text(condition.evaluatedAt()), condition.summary());
        }

        private static String text(Instant time) {
            return time == null ? null : time.toString();
        }
    }
}
