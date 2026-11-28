package at.pegelhub.modules.quality.api;

import at.pegelhub.modules.quality.domain.ProfileConfig;
import at.pegelhub.modules.quality.domain.QualityDefinition;
import at.pegelhub.modules.quality.domain.QualityRules;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProfileYamlTest {

    private final ProfileConfig profile = new ProfileConfig("Donau", true, new QualityDefinition(
            List.of(UUID.randomUUID()),
            new QualityRules(new QualityRules.Range(0, 500), 20.0, 600, null),
            1200, 60, UUID.randomUUID()));

    @Test
    void aProfileSurvivesExportAndImport() {
        assertThat(ProfileYaml.read(ProfileYaml.write(profile))).isEqualTo(profile);
    }

    @Test
    void misspelledAndInvalidDocumentsAreRejected() {
        var document = ProfileYaml.write(profile);

        assertThatThrownBy(() -> ProfileYaml.read(document.replace("jumpThreshold", "jumpTreshold")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProfileYaml.read(document.replace("lookbackSeconds: 1200", "lookbackSeconds: 0")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProfileYaml.read("")).isInstanceOf(IllegalArgumentException.class);
    }
}
