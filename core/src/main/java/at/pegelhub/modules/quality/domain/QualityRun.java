package at.pegelhub.modules.quality.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * A finished run. It never changes, except that it shows the profile's current name.
 *
 * @param findingCount can exceed the number of stored findings
 * @param error        why the run or its output failed, or null
 */
public record QualityRun(
        UUID id,
        UUID profileId,
        String profileName,
        QualityDefinition definition,
        State state,
        Instant startedAt,
        Instant completedAt,
        int findingCount,
        OutputState outputState,
        String error) {

    /** INCOMPLETE: input was missing or ambiguous, so there is a DATA finding. */
    public enum State { PASSED, FINDINGS, INCOMPLETE, ERROR }

    /** NONE: the profile has no output, or the result did not allow one. */
    public enum OutputState { NONE, WRITTEN, FAILED }
}
