package at.pegelhub.modules.quality.application;

import at.pegelhub.modules.quality.domain.ConditionPeriod;
import at.pegelhub.modules.quality.domain.Finding;
import at.pegelhub.modules.quality.domain.ProfileCondition;
import at.pegelhub.modules.quality.domain.ProfileConfig;
import at.pegelhub.modules.quality.domain.QualityProfile;
import at.pegelhub.modules.quality.domain.QualityRun;
import at.pegelhub.shared.api.Page;

import java.util.List;
import java.util.UUID;

/** Edits QA profiles and reads their conditions, runs and findings. */
public interface QualityService {

    // Profiles

    List<QualityProfile> profiles();

    QualityProfile profile(UUID id);

    QualityProfile create(ProfileConfig config);

    /** Never waits for a run: one that is in progress finishes with the definition it started with. */
    QualityProfile update(UUID id, ProfileConfig config);

    /** Makes the profile due now instead of at its next interval; the worker picks it up. */
    void requestRun(UUID id);

    // Conditions

    /**
     * What monitoring should report for each enabled profile. A missing or overdue evaluation is UNKNOWN, never
     * the last state.
     */
    List<ProfileCondition> conditions();

    /** Newest first, for one profile or, with null, for all of them. */
    Page<ConditionPeriod> conditionHistory(UUID profileId, int offset, int limit);

    // Runs

    /** Newest first, for one profile or, with null, for all of them. */
    Page<QualityRun> runs(UUID profileId, int offset, int limit);

    QualityRun run(UUID id);

    Page<Finding> findings(UUID runId, int offset, int limit);
}
