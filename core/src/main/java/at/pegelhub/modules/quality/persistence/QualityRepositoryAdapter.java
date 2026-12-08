package at.pegelhub.modules.quality.persistence;

import at.pegelhub.modules.quality.domain.ConditionPeriod;
import at.pegelhub.modules.quality.domain.Finding;
import at.pegelhub.modules.quality.domain.ProfileConfig;
import at.pegelhub.modules.quality.domain.QualityCondition;
import at.pegelhub.modules.quality.domain.QualityDefinition;
import at.pegelhub.modules.quality.domain.QualityProfile;
import at.pegelhub.modules.quality.domain.QualityRules;
import at.pegelhub.modules.quality.domain.QualityRun;
import at.pegelhub.modules.quality.domain.StartedRun;
import at.pegelhub.shared.api.Page;
import at.pegelhub.shared.error.NotFoundException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.IntStream;

import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toMap;

/**
 * Maps QA profiles, runs, findings and condition periods to their tables. Runs and condition periods keep only
 * their profile's ID, so they always show its current name. Methods that are a unit of work by themselves run in
 * a transaction of their own; the others join their caller's.
 */
@Repository
class QualityRepositoryAdapter implements QualityRepository {

    /** A stuck sensor can cause one finding per value. */
    private static final int MAX_STORED_FINDINGS = 100;

    /** The evidence that findings carry; each kind has a column. */
    private static final Set<String> EVIDENCE = Set.of("value", "previous", "min", "max");

    private final SpringDataQualityProfileRepository profiles;
    private final SpringDataQualityRunRepository runs;
    private final SpringDataQualityFindingRepository storedFindings;
    private final SpringDataQualityConditionPeriodRepository conditionPeriods;

    QualityRepositoryAdapter(
            SpringDataQualityProfileRepository profiles,
            SpringDataQualityRunRepository runs,
            SpringDataQualityFindingRepository storedFindings,
            SpringDataQualityConditionPeriodRepository conditionPeriods) {
        this.profiles = requireNonNull(profiles);
        this.runs = requireNonNull(runs);
        this.storedFindings = requireNonNull(storedFindings);
        this.conditionPeriods = requireNonNull(conditionPeriods);
    }

    // Profiles

    @Override
    public List<QualityProfile> profiles() {
        var openPeriods = conditionPeriods.findByEndedAtIsNull().stream()
                .collect(toMap(QualityConditionPeriodEntity::profileId, Function.identity()));
        return profiles.findAll(Sort.by("name", "id")).stream()
                .map(profile -> toProfile(profile, openPeriods.get(profile.id())))
                .toList();
    }

    @Override
    public QualityProfile profile(UUID id) {
        var profile = profiles.findById(id).orElseThrow(() -> profileNotFound(id));
        return toProfile(profile, openPeriod(id));
    }

    @Override
    public QualityProfile lockProfile(UUID id) {
        var profile = profiles.findByIdForUpdate(id).orElseThrow(() -> profileNotFound(id));
        // Read after locking, so the open period is the one the previous lock holder left.
        return toProfile(profile, openPeriod(id));
    }

    @Override
    public void save(UUID id, ProfileConfig config, Instant nextRunAt) {
        var definition = config.definition();
        profiles.save(new QualityProfileEntity(
                id, config.name(), config.enabled(), nextRunAt, toColumns(definition), definition.inputs()));
    }

    @Override
    @Transactional
    public void requestRun(UUID id, Instant now) {
        profiles.makeDue(id, now);
    }

    @Override
    @Transactional
    public Optional<StartedRun> startDueRun(Instant now) {
        var due = profiles.findLongestDueForUpdate(now);
        if (due.isEmpty()) {
            return Optional.empty();
        }

        var profile = due.get();
        var definition = toDefinition(profile.definition(), profile.inputs());
        profiles.scheduleNextRun(profile.id(), now.plusSeconds(definition.intervalSeconds()));
        return Optional.of(new StartedRun(profile.id(), definition, now));
    }

    // Runs and findings

    @Override
    public void saveRun(
            StartedRun run,
            Instant completedAt,
            QualityRun.State state,
            List<Finding> findings,
            QualityRun.OutputState outputState,
            String error) {
        var runId = UUID.randomUUID();
        var definition = run.definition();
        runs.save(new QualityRunEntity(
                runId, run.profileId(), state.name(), run.startedAt(), completedAt, findings.size(),
                outputState.name(), error, toColumns(definition), definition.inputs()));

        int stored = Math.min(findings.size(), MAX_STORED_FINDINGS);
        storedFindings.saveAll(IntStream.range(0, stored)
                .mapToObj(ordinal -> toEntity(runId, ordinal, findings.get(ordinal)))
                .toList());
    }

    @Override
    public QualityRun run(UUID id) {
        var run = runs.findById(id).orElseThrow(() -> runNotFound(id));
        return toRun(run, profileNames(List.of(run.profileId())));
    }

    @Override
    public Page<QualityRun> runs(UUID profileId, int offset, int limit) {
        var page = profileId == null
                ? runs.findNewestFirst(offset, limit)
                : runs.findNewestFirstByProfileId(profileId, offset, limit);
        long total = profileId == null ? runs.count() : runs.countByProfileId(profileId);

        var names = profileNames(page.stream().map(QualityRunEntity::profileId).toList());
        return new Page<>(page.stream().map(run -> toRun(run, names)).toList(), offset, limit, total);
    }

    @Override
    public Page<Finding> findings(UUID runId, int offset, int limit) {
        if (!runs.existsById(runId)) {
            throw runNotFound(runId);
        }

        var page = storedFindings.findInEvaluationOrder(runId, offset, limit).stream()
                .map(QualityRepositoryAdapter::toFinding)
                .toList();
        return new Page<>(page, offset, limit, storedFindings.countByKeyRunId(runId));
    }

    @Override
    @Transactional
    public void deleteRuns(Instant before) {
        runs.deleteStartedBefore(before);
    }

    // Conditions

    @Override
    public void openCondition(UUID profileId, QualityCondition condition) {
        conditionPeriods.save(new QualityConditionPeriodEntity(
                profileId, condition.state().name(), condition.since(), condition.evaluatedAt(), condition.summary()));
    }

    @Override
    public void continueCondition(UUID profileId, QualityCondition condition) {
        conditionPeriods.continueOpenPeriod(profileId, condition.evaluatedAt(), condition.summary());
    }

    @Override
    public void closeCondition(UUID profileId, Instant endedAt) {
        conditionPeriods.closeOpenPeriod(profileId, endedAt);
    }

    @Override
    public Page<ConditionPeriod> conditionHistory(UUID profileId, int offset, int limit) {
        var page = profileId == null
                ? conditionPeriods.findNewestFirst(offset, limit)
                : conditionPeriods.findNewestFirstByProfileId(profileId, offset, limit);
        long total = profileId == null ? conditionPeriods.count() : conditionPeriods.countByProfileId(profileId);

        var names = profileNames(page.stream().map(QualityConditionPeriodEntity::profileId).toList());
        return new Page<>(page.stream().map(period -> toConditionPeriod(period, names)).toList(), offset, limit, total);
    }

    @Override
    @Transactional
    public void deleteConditionPeriods(Instant before) {
        conditionPeriods.deleteEndedBefore(before);
    }

    private QualityConditionPeriodEntity openPeriod(UUID profileId) {
        return conditionPeriods.findByProfileIdAndEndedAtIsNull(profileId).orElse(null);
    }

    private Map<UUID, String> profileNames(Collection<UUID> profileIds) {
        return profiles.findAllById(Set.copyOf(profileIds)).stream()
                .collect(toMap(QualityProfileEntity::id, QualityProfileEntity::name));
    }

    // Mapping

    private static QualityProfile toProfile(QualityProfileEntity profile, QualityConditionPeriodEntity openPeriod) {
        var config = new ProfileConfig(
                profile.name(), profile.enabled(), toDefinition(profile.definition(), profile.inputs()));
        var condition = openPeriod == null ? null : new QualityCondition(
                QualityCondition.State.valueOf(openPeriod.state()),
                openPeriod.summary(),
                openPeriod.startedAt(),
                openPeriod.evaluatedAt());
        return new QualityProfile(profile.id(), config, profile.nextRunAt(), condition);
    }

    private static QualityDefinitionColumns toColumns(QualityDefinition definition) {
        var rules = definition.rules();
        var range = rules.range();
        return new QualityDefinitionColumns(
                definition.lookbackSeconds(),
                definition.intervalSeconds(),
                definition.output(),
                range == null ? null : range.min(),
                range == null ? null : range.max(),
                rules.jumpThreshold(),
                rules.frozenSeconds(),
                rules.maxDeviation());
    }

    private static QualityDefinition toDefinition(QualityDefinitionColumns columns, List<UUID> inputs) {
        // The schema allows only both range bounds or neither.
        var range = columns.rangeMin() == null ? null : new QualityRules.Range(columns.rangeMin(), columns.rangeMax());
        var rules = new QualityRules(range, columns.jumpThreshold(), columns.frozenSeconds(), columns.maxDeviation());
        return new QualityDefinition(
                inputs, rules, columns.lookbackSeconds(), columns.intervalSeconds(), columns.output());
    }

    private static QualityRun toRun(QualityRunEntity run, Map<UUID, String> profileNames) {
        return new QualityRun(
                run.id(),
                run.profileId(),
                profileNames.get(run.profileId()),
                toDefinition(run.definition(), run.inputs()),
                QualityRun.State.valueOf(run.state()),
                run.startedAt(),
                run.completedAt(),
                run.findingCount(),
                QualityRun.OutputState.valueOf(run.outputState()),
                run.error());
    }

    private static QualityFindingEntity toEntity(UUID runId, int ordinal, Finding finding) {
        var evidence = finding.evidence();
        // New evidence needs a column first; it must never be dropped silently.
        if (!EVIDENCE.containsAll(evidence.keySet())) {
            throw new IllegalStateException("Finding evidence without a column: " + evidence.keySet());
        }
        return new QualityFindingEntity(
                runId, ordinal, finding.rule().name(), finding.timeSeriesIds(), finding.observedAt(),
                finding.message(),
                evidence.get("value"), evidence.get("previous"), evidence.get("min"), evidence.get("max"));
    }

    private static Finding toFinding(QualityFindingEntity finding) {
        var evidence = new HashMap<String, Double>();
        evidence.put("value", finding.value());
        evidence.put("previous", finding.previous());
        evidence.put("min", finding.min());
        evidence.put("max", finding.max());
        evidence.values().removeIf(Objects::isNull);

        return new Finding(
                Finding.Rule.valueOf(finding.rule()),
                finding.timeSeriesIds(),
                finding.observedAt(),
                finding.message(),
                evidence);
    }

    private static ConditionPeriod toConditionPeriod(
            QualityConditionPeriodEntity period, Map<UUID, String> profileNames) {
        return new ConditionPeriod(
                period.profileId(),
                profileNames.get(period.profileId()),
                QualityCondition.State.valueOf(period.state()),
                period.startedAt(),
                period.endedAt(),
                period.evaluatedAt(),
                period.summary());
    }

    private static NotFoundException profileNotFound(UUID id) {
        return new NotFoundException("QA profile not found: " + id);
    }

    private static NotFoundException runNotFound(UUID id) {
        return new NotFoundException("QA run not found: " + id);
    }
}
