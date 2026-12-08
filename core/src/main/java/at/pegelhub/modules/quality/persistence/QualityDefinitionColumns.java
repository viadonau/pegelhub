package at.pegelhub.modules.quality.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.util.UUID;

/**
 * The definition columns that a profile and each of its runs share. Inputs are not among them, because each
 * keeps its inputs in a table of its own. Null rule columns switch that rule off.
 */
@Embeddable
record QualityDefinitionColumns(
        @Column(nullable = false) int lookbackSeconds,
        @Column(nullable = false) int intervalSeconds,
        @Column(name = "output_time_series_id") UUID output,
        Double rangeMin,
        Double rangeMax,
        Double jumpThreshold,
        Integer frozenSeconds,
        Double maxDeviation) { }
