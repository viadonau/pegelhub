package at.pegelhub.modules.quality.api;

import at.pegelhub.modules.quality.application.QualityProperties;
import at.pegelhub.modules.quality.application.QualityService;
import at.pegelhub.modules.quality.domain.ConditionPeriod;
import at.pegelhub.modules.quality.domain.Finding;
import at.pegelhub.modules.quality.domain.ProfileCondition;
import at.pegelhub.modules.quality.domain.ProfileConfig;
import at.pegelhub.modules.quality.domain.QualityProfile;
import at.pegelhub.modules.quality.domain.QualityRun;
import at.pegelhub.shared.api.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

import static java.util.Objects.requireNonNull;

/** Administrators configure profiles; monitoring users read conditions and runs (see SecurityConfiguration). */
@RestController
@RequestMapping("/api/v1/quality")
@Tag(name = "Quality", description = "openapi.quality.quality-controller.configure-quality-checks-and-read-results")
@SecurityRequirement(name = "bearerAuth")
public class QualityController {

    private final QualityService quality;
    private final QualityProperties properties;

    public QualityController(QualityService quality, QualityProperties properties) {
        this.quality = requireNonNull(quality);
        this.properties = requireNonNull(properties);
    }

    @Operation(operationId = "getQualityStatus", summary = "openapi.quality.quality-controller.gets-the-status")
    @GetMapping("/status")
    public QualityStatus status() {
        return new QualityStatus(properties.enabled());
    }

    /** Whether QA execution is switched on. */
    public record QualityStatus(boolean enabled) { }

    // Profiles

    @Operation(operationId = "listQualityProfiles", summary = "openapi.quality.quality-controller.lists-profiles")
    @GetMapping("/profiles")
    public List<QualityProfile> profiles() {
        return quality.profiles();
    }

    @Operation(operationId = "getQualityProfile", summary = "openapi.quality.quality-controller.gets-a-profile")
    @GetMapping("/profiles/{id}")
    public QualityProfile profile(@PathVariable UUID id) {
        return quality.profile(id);
    }

    @Operation(operationId = "createQualityProfile", summary = "openapi.quality.quality-controller.creates-a-profile")
    @PostMapping("/profiles")
    @ResponseStatus(HttpStatus.CREATED)
    public QualityProfile create(@RequestBody ProfileConfig config) {
        return quality.create(config);
    }

    @Operation(operationId = "updateQualityProfile", summary = "openapi.quality.quality-controller.updates-a-profile")
    @PutMapping("/profiles/{id}")
    public QualityProfile update(@PathVariable UUID id, @RequestBody ProfileConfig config) {
        return quality.update(id, config);
    }

    @Operation(operationId = "exportQualityProfile", summary = "openapi.quality.quality-controller.exports-a-profile")
    @GetMapping(value = "/profiles/{id}/export", produces = MediaType.APPLICATION_YAML_VALUE)
    public String exportProfile(@PathVariable UUID id) {
        return ProfileYaml.write(quality.profile(id).configuration());
    }

    @Operation(operationId = "importQualityProfile", summary = "openapi.quality.quality-controller.imports-a-profile")
    @PostMapping(value = "/profiles/import", consumes = MediaType.APPLICATION_YAML_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public QualityProfile importProfile(@RequestBody String document) {
        return quality.create(ProfileYaml.read(document));
    }

    @Operation(operationId = "requestQualityRun", summary = "openapi.quality.quality-controller.requests-a-run")
    @PostMapping("/profiles/{id}/run")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestRun(@PathVariable UUID id) {
        quality.requestRun(id);
    }

    // Results

    @Operation(operationId = "listQualityConditions", summary = "openapi.quality.quality-controller.lists-conditions")
    @GetMapping("/conditions")
    public List<ProfileCondition> conditions() {
        return quality.conditions();
    }

    @Operation(
            operationId = "listQualityConditionHistory",
            summary = "openapi.quality.quality-controller.lists-condition-periods")
    @GetMapping("/conditions/history")
    public Page<ConditionPeriod> conditionHistory(
            @RequestParam(required = false) UUID profileId,
            @RequestParam(defaultValue = "0") @Min(0) int offset,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        return quality.conditionHistory(profileId, offset, limit);
    }

    @Operation(operationId = "listQualityRuns", summary = "openapi.quality.quality-controller.lists-runs")
    @GetMapping("/runs")
    public Page<QualityRun> runs(
            @RequestParam(required = false) UUID profileId,
            @RequestParam(defaultValue = "0") @Min(0) int offset,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        return quality.runs(profileId, offset, limit);
    }

    @Operation(operationId = "getQualityRun", summary = "openapi.quality.quality-controller.gets-a-run")
    @GetMapping("/runs/{id}")
    public QualityRun run(@PathVariable UUID id) {
        return quality.run(id);
    }

    @Operation(operationId = "listQualityFindings", summary = "openapi.quality.quality-controller.lists-findings")
    @GetMapping("/runs/{id}/findings")
    public Page<Finding> findings(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") @Min(0) int offset,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        return quality.findings(id, offset, limit);
    }
}
