package at.pegelhub.modules.quality.application;

import at.pegelhub.connector.domain.ConnectorId;
import at.pegelhub.measurement.application.InternalConnectorService;
import at.pegelhub.modules.quality.domain.ConditionPeriod;
import at.pegelhub.modules.quality.domain.Finding;
import at.pegelhub.modules.quality.domain.ProfileCondition;
import at.pegelhub.modules.quality.domain.ProfileConfig;
import at.pegelhub.modules.quality.domain.QualityCondition;
import at.pegelhub.modules.quality.domain.QualityDefinition;
import at.pegelhub.modules.quality.domain.QualityProfile;
import at.pegelhub.modules.quality.domain.QualityRun;
import at.pegelhub.modules.quality.persistence.QualityRepository;
import at.pegelhub.shared.api.Page;
import at.pegelhub.shared.error.MetadataConflictException;
import at.pegelhub.timeseries.domain.TimeSeriesId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static java.util.Objects.requireNonNull;

@Service
class QualityServiceImpl implements QualityService {

    /** Every profile's internal connector has this name; their IDs tell them apart. */
    private static final String CONNECTOR_NAME = "PegelHub QA";

    private final QualityRepository repository;
    private final InternalConnectorService connectors;
    private final QualityProperties properties;
    private final Clock clock;

    QualityServiceImpl(
            QualityRepository repository,
            InternalConnectorService connectors,
            QualityProperties properties,
            Clock clock) {
        this.repository = requireNonNull(repository);
        this.connectors = requireNonNull(connectors);
        this.properties = requireNonNull(properties);
        this.clock = requireNonNull(clock);
    }

    // Profiles

    @Override
    public List<QualityProfile> profiles() {
        return repository.profiles();
    }

    @Override
    public QualityProfile profile(UUID id) {
        return repository.profile(id);
    }

    @Override
    @Transactional
    public QualityProfile create(ProfileConfig config) {
        requireNonNull(config);
        var id = connectors.register(CONNECTOR_NAME).value();

        bind(id, config.definition());
        repository.save(id, config, nextRun(config));
        return repository.profile(id);
    }

    @Override
    @Transactional
    public QualityProfile update(UUID id, ProfileConfig config) {
        requireNonNull(config);
        var existing = repository.lockProfile(id);
        var previous = existing.configuration();
        boolean redefined = !config.definition().equals(previous.definition());

        // Switching a profile off must work even if one of its inputs became inactive.
        if (config.enabled() || redefined) {
            bind(id, config.definition());
        }

        // Other edits keep the schedule, so they never postpone a run that was requested.
        boolean reschedule = config.enabled() != previous.enabled()
                || config.definition().intervalSeconds() != previous.definition().intervalSeconds();
        repository.save(id, config, reschedule ? nextRun(config) : existing.nextRunAt());

        // A disabled profile is not monitored, and nothing has evaluated a new definition yet.
        if (existing.condition() != null && (!config.enabled() || redefined)) {
            repository.closeCondition(id, existing.condition().endAt(
                    clock.instant(), previous.definition().overdueAfter()));
        }
        return repository.profile(id);
    }

    @Override
    public void requestRun(UUID id) {
        if (!properties.enabled() || !profile(id).configuration().enabled()) {
            throw new MetadataConflictException("QA execution is disabled");
        }

        repository.requestRun(id, clock.instant());
    }

    private void bind(UUID id, QualityDefinition definition) {
        requireSameProperty(definition);

        var output = definition.output();
        connectors.assignOutput(new ConnectorId(id), output == null ? null : new TimeSeriesId(output));
    }

    /** Series that measure the same property also share its canonical unit. */
    private void requireSameProperty(QualityDefinition definition) {
        long properties = Stream.concat(definition.inputs().stream(), Stream.ofNullable(definition.output()))
                .map(id -> connectors.requireActive(new TimeSeriesId(id)).observedProperty())
                .distinct()
                .count();
        if (properties > 1) {
            throw new IllegalArgumentException("Inputs and output must have the same observed property");
        }
    }

    /** One interval from now, or null for a disabled profile. */
    private Instant nextRun(ProfileConfig config) {
        return config.enabled() ? clock.instant().plusSeconds(config.definition().intervalSeconds()) : null;
    }

    // Conditions

    @Override
    public List<ProfileCondition> conditions() {
        var now = clock.instant();
        return repository.profiles().stream()
                .filter(profile -> profile.configuration().enabled())
                .map(profile -> new ProfileCondition(
                        profile.id(), profile.configuration().name(), currentCondition(profile, now)))
                .toList();
    }

    private QualityCondition currentCondition(QualityProfile profile, Instant now) {
        if (!properties.enabled()) {
            return QualityCondition.unknown("QA-Ausführung deaktiviert");
        }
        if (profile.condition() == null) {
            return QualityCondition.unknown("Noch kein Prüflauf");
        }
        return profile.condition().asOf(now, profile.configuration().definition().overdueAfter());
    }

    @Override
    public Page<ConditionPeriod> conditionHistory(UUID profileId, int offset, int limit) {
        return repository.conditionHistory(profileId, offset, limit);
    }

    // Runs

    @Override
    public Page<QualityRun> runs(UUID profileId, int offset, int limit) {
        return repository.runs(profileId, offset, limit);
    }

    @Override
    public QualityRun run(UUID id) {
        return repository.run(id);
    }

    @Override
    public Page<Finding> findings(UUID runId, int offset, int limit) {
        return repository.findings(runId, offset, limit);
    }
}
