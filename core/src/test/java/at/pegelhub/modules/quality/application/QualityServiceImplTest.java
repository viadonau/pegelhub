package at.pegelhub.modules.quality.application;

import at.pegelhub.measurement.application.InternalConnectorService;
import at.pegelhub.modules.quality.domain.ProfileCondition;
import at.pegelhub.modules.quality.domain.ProfileConfig;
import at.pegelhub.modules.quality.domain.QualityCondition;
import at.pegelhub.modules.quality.domain.QualityDefinition;
import at.pegelhub.modules.quality.domain.QualityProfile;
import at.pegelhub.modules.quality.domain.QualityRules;
import at.pegelhub.modules.quality.persistence.QualityRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class QualityServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");

    private final QualityRepository repository = mock(QualityRepository.class);

    @Test
    void conditionsCoverEnabledProfilesOnly() {
        var current = evaluatedAt(NOW.minusSeconds(30));
        when(repository.profiles()).thenReturn(List.of(
                profile("Enabled", true, current), profile("Disabled", false, current)));

        assertThat(service(true).conditions()).singleElement().satisfies(profile -> {
            assertThat(profile.name()).isEqualTo("Enabled");
            assertThat(profile.condition()).isEqualTo(current);
        });
    }

    @Test
    void aMissingOrOverdueEvaluationIsUnknownRatherThanTheLastState() {
        when(repository.profiles()).thenReturn(List.of(
                profile("New", true, null), profile("Overdue", true, evaluatedAt(NOW.minusSeconds(301)))));

        assertThat(service(true).conditions()).extracting(ProfileCondition::condition).satisfiesExactly(
                missing -> {
                    assertThat(missing.state()).isEqualTo(QualityCondition.State.UNKNOWN);
                    assertThat(missing.summary()).isEqualTo("Noch kein Prüflauf");
                },
                overdue -> {
                    assertThat(overdue.state()).isEqualTo(QualityCondition.State.UNKNOWN);
                    assertThat(overdue.summary()).startsWith("Prüfung überfällig");
                });
    }

    @Test
    void everyConditionIsUnknownWhileExecutionIsSwitchedOff() {
        when(repository.profiles()).thenReturn(List.of(profile("Enabled", true, evaluatedAt(NOW))));

        assertThat(service(false).conditions()).singleElement().satisfies(profile -> {
            assertThat(profile.condition().state()).isEqualTo(QualityCondition.State.UNKNOWN);
            assertThat(profile.condition().summary()).isEqualTo("QA-Ausführung deaktiviert");
        });
    }

    private QualityService service(boolean enabled) {
        return new QualityServiceImpl(repository, mock(InternalConnectorService.class),
                new QualityProperties(enabled, 30, 730), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static QualityCondition evaluatedAt(Instant time) {
        return QualityCondition.evaluated(List.of(), time);
    }

    private static QualityProfile profile(String name, boolean enabled, QualityCondition condition) {
        var definition = new QualityDefinition(List.of(UUID.randomUUID()), QualityRules.NONE, 1200, 60, null);
        return new QualityProfile(
                UUID.randomUUID(), new ProfileConfig(name, enabled, definition), enabled ? NOW : null, condition);
    }
}
