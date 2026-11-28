package at.pegelhub.modules.quality.application;

import at.pegelhub.modules.quality.domain.Finding;
import at.pegelhub.modules.quality.domain.QualityCondition;
import at.pegelhub.modules.quality.domain.QualityEvaluator;
import at.pegelhub.modules.quality.domain.QualityRun;
import at.pegelhub.modules.quality.domain.StartedRun;
import at.pegelhub.modules.quality.persistence.QualityRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

import static java.util.Objects.requireNonNull;

/** Saves a finished run, its findings and the profile's condition in one transaction. */
@Service
public class QualityRunRecorder {

    private final QualityRepository repository;
    private final Clock clock;

    public QualityRunRecorder(QualityRepository repository, Clock clock) {
        this.repository = requireNonNull(repository);
        this.clock = requireNonNull(clock);
    }

    /** @param outputError why the result's output could not be written, or null */
    @Transactional
    public void record(StartedRun run, QualityEvaluator.Result result, String outputError) {
        var completedAt = clock.instant();
        var findings = result.findings();

        repository.saveRun(
                run, completedAt, runState(findings), findings, outputState(result, outputError), outputError);
        updateCondition(run, QualityCondition.evaluated(findings, completedAt));
    }

    /** Records that a run could not read or evaluate its inputs. */
    @Transactional
    public void recordFailure(StartedRun run, String error) {
        var completedAt = clock.instant();

        repository.saveRun(run, completedAt, QualityRun.State.ERROR, List.of(), QualityRun.OutputState.NONE, error);
        updateCondition(run, QualityCondition.failed(error, completedAt));
    }

    private static QualityRun.State runState(List<Finding> findings) {
        if (findings.isEmpty()) {
            return QualityRun.State.PASSED;
        }
        boolean inputUnusable = findings.stream().anyMatch(finding -> finding.rule() == Finding.Rule.DATA);
        return inputUnusable ? QualityRun.State.INCOMPLETE : QualityRun.State.FINDINGS;
    }

    private static QualityRun.OutputState outputState(QualityEvaluator.Result result, String outputError) {
        if (result.output() == null) {
            return QualityRun.OutputState.NONE;
        }
        return outputError == null ? QualityRun.OutputState.WRITTEN : QualityRun.OutputState.FAILED;
    }

    /** Continues the open condition period while its state holds; otherwise the next period starts. */
    private void updateCondition(StartedRun run, QualityCondition condition) {
        var profile = repository.lockProfile(run.profileId());
        var config = profile.configuration();
        if (!config.enabled() || !config.definition().equals(run.definition())) {
            return; // An edit during the run ended the condition it would describe.
        }

        var open = profile.condition();
        var now = condition.evaluatedAt();
        var overdueAfter = run.definition().overdueAfter();

        // After a gap in evaluation a new period starts even if the state is the same.
        if (open != null && open.state() == condition.state() && !open.overdue(now, overdueAfter)) {
            repository.continueCondition(profile.id(), condition);
            return;
        }
        if (open != null) {
            repository.closeCondition(profile.id(), open.endAt(now, overdueAfter));
        }
        repository.openCondition(profile.id(), condition);
    }
}
