package at.pegelhub.modules.quality.domain;

import static at.pegelhub.shared.validation.Validations.normalizeRequired;
import static java.util.Objects.requireNonNull;

/** The editable part of a profile, as exchanged by the API and by YAML import and export. */
public record ProfileConfig(String name, boolean enabled, QualityDefinition definition) {

    public ProfileConfig {
        name = normalizeRequired(name, "Profile name must not be blank");
        // Monitoring tools show the name as part of one line.
        if (name.length() > 200 || name.lines().count() > 1) {
            throw new IllegalArgumentException("Profile name must be one line of at most 200 characters");
        }
        requireNonNull(definition);
    }
}
