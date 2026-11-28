package at.pegelhub.modules.quality.persistence;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;

import java.io.Serializable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One finding of a run. Value, previous, min and max hold its evidence; each is null where the rule has none. */
@Entity
@Table(name = "quality_finding")
class QualityFindingEntity {
    @EmbeddedId private Key key;
    @Column(nullable = false, length = 9) private String rule;
    @Column private Instant observedAt;
    @Column(nullable = false) private String message;
    @Column private Double value;
    @Column private Double previous;
    @Column private Double min;
    @Column private Double max;

    /** Loaded with the finding, and for a whole page in one query. */
    @ElementCollection(fetch = FetchType.EAGER)
    @BatchSize(size = 200)
    @CollectionTable(name = "quality_finding_time_series", joinColumns = {
            @JoinColumn(name = "run_id", referencedColumnName = "run_id"),
            @JoinColumn(name = "ordinal", referencedColumnName = "ordinal")})
    @OrderColumn(name = "position")
    @Column(name = "time_series_id", nullable = false)
    private List<UUID> timeSeriesIds = new ArrayList<>();

    protected QualityFindingEntity() { }

    QualityFindingEntity(UUID runId, int ordinal, String rule, List<UUID> timeSeriesIds, Instant observedAt,
                         String message, Double value, Double previous, Double min, Double max) {
        this.key = new Key(runId, ordinal);
        this.rule = rule;
        this.timeSeriesIds = new ArrayList<>(timeSeriesIds);
        this.observedAt = observedAt;
        this.message = message;
        this.value = value;
        this.previous = previous;
        this.min = min;
        this.max = max;
    }

    String rule() { return rule; }
    List<UUID> timeSeriesIds() { return timeSeriesIds; }
    Instant observedAt() { return observedAt; }
    String message() { return message; }
    Double value() { return value; }
    Double previous() { return previous; }
    Double min() { return min; }
    Double max() { return max; }

    /** A run's findings are numbered from 0 in evaluation order. Columns are named for the series table's join. */
    @Embeddable
    record Key(@Column(name = "run_id") UUID runId, @Column(name = "ordinal") int ordinal) implements Serializable { }
}
