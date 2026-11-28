package at.pegelhub.modules.quality.application;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration of QA execution. Runs and findings are kept for recent investigation, condition periods as the
 * long-term record.
 *
 * @param enabled switches execution on; each profile also has its own switch
 */
@ConfigurationProperties(prefix = "pegelhub.quality")
@Validated
public record QualityProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("30") @Positive int runRetentionDays,
        @DefaultValue("730") @Positive int conditionRetentionDays) {
}
