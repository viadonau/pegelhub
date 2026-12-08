package at.pegelhub.modules.quality.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * A profile with its schedule and current condition. Its ID is also the ID of the internal connector it
 * writes as.
 *
 * @param nextRunAt null while the profile is disabled
 * @param condition null before the first evaluation
 */
public record QualityProfile(
        UUID id,
        ProfileConfig configuration,
        Instant nextRunAt,
        QualityCondition condition) { }
