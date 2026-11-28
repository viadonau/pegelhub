package at.pegelhub.modules.quality.domain;

import java.util.UUID;

/** What monitoring should report for one enabled profile. */
public record ProfileCondition(UUID profileId, String name, QualityCondition condition) { }
