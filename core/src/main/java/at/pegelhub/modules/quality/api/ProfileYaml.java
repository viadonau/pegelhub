package at.pegelhub.modules.quality.api;

import at.pegelhub.modules.quality.domain.ProfileConfig;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** The YAML document that exports and imports a profile. */
final class ProfileYaml {

    /** Unknown fields are rejected, so a misspelled rule is not silently dropped. */
    private static final YAMLMapper MAPPER = YAMLMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private ProfileYaml() { }

    static String write(ProfileConfig config) {
        return MAPPER.writeValueAsString(config);
    }

    static ProfileConfig read(String document) {
        try {
            return MAPPER.readValue(document, ProfileConfig.class);
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("Invalid profile document", exception);
        }
    }
}
