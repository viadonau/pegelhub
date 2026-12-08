package at.pegelhub.modules.quality.persistence;

import at.pegelhub.modules.quality.domain.ConditionPeriod;
import at.pegelhub.modules.quality.domain.Finding;
import at.pegelhub.modules.quality.domain.ProfileConfig;
import at.pegelhub.modules.quality.domain.QualityCondition;
import at.pegelhub.modules.quality.domain.QualityProfile;
import at.pegelhub.modules.quality.domain.QualityRun;
import at.pegelhub.modules.quality.domain.StartedRun;
import at.pegelhub.shared.api.Page;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stores QA profiles, runs, findings and condition periods. */
public interface QualityRepository {

    // Profiles

    /** Ordered by name. */
    List<QualityProfile> profiles();

    QualityProfile profile(UUID id);

    /**
     * Locks the profile until the caller's transaction ends, so an edit and a run's result apply one after the
     * other, each seeing what the other committed.
     */
    QualityProfile lockProfile(UUID id);

    /** Creates or replaces a profile; {@code nextRunAt} is null for a disabled one. */
    void save(UUID id, ProfileConfig config, Instant nextRunAt);

    /** Makes the profile due now unless it already is. Has no effect on a disabled profile. */
    void requestRun(UUID id, Instant now);

    /**
     * Starts a run of the profile that has been due longest, if any, and schedules its next one. Missed runs are
     * not made up for.
     */
    Optional<StartedRun> startDueRun(Instant now);

    // Runs and findings

    /** Saves a finished run with its first findings. It never changes afterwards. */
    void saveRun(
            StartedRun run,
            Instant completedAt,
            QualityRun.State state,
            List<Finding> findings,
            QualityRun.OutputState outputState,
            String error);

    QualityRun run(UUID id);

    /** Newest first; a null profile ID selects all profiles. */
    Page<QualityRun> runs(UUID profileId, int offset, int limit);

    /** In evaluation order. */
    Page<Finding> findings(UUID runId, int offset, int limit);

    /** Deletes the runs that started before the given time, with their findings. */
    void deleteRuns(Instant before);

    // Conditions

    /** Starts a new period; a previous one must have been closed. */
    void openCondition(UUID profileId, QualityCondition condition);

    /** Extends the open period to another run with the same state. */
    void continueCondition(UUID profileId, QualityCondition condition);

    void closeCondition(UUID profileId, Instant endedAt);

    /** Newest first; a null profile ID selects all profiles. */
    Page<ConditionPeriod> conditionHistory(UUID profileId, int offset, int limit);

    /** Deletes the periods that ended before the given time; an open period is always kept. */
    void deleteConditionPeriods(Instant before);
}
