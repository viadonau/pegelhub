package at.pegelhub.modules.quality.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * A span of consecutive runs with the same state. It ends when the state changes, the profile is disabled or
 * redefined, or evaluation stops for too long; then it ends at its last evaluation.
 *
 * @param until   null while the period is open
 * @param summary that of the latest run
 */
public record ConditionPeriod(
        UUID profileId,
        String profileName,
        QualityCondition.State state,
        Instant since,
        Instant until,
        Instant evaluatedAt,
        String summary) { }
