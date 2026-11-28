package at.pegelhub.modules.quality.domain;

import java.time.Instant;
import java.util.UUID;

/** A run in progress, with the profile's definition when it started. It is saved only once it has finished. */
public record StartedRun(UUID profileId, QualityDefinition definition, Instant startedAt) { }
