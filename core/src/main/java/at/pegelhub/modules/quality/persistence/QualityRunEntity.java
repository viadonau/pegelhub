package at.pegelhub.modules.quality.persistence;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A finished run with a copy of the definition it evaluated. */
@Entity
@Table(name = "quality_run")
class QualityRunEntity {
    @Id private UUID id;
    @Column(nullable = false) private UUID profileId;
    @Column(nullable = false, length = 10) private String state;
    @Column(nullable = false) private Instant startedAt;
    @Column(nullable = false) private Instant completedAt;
    @Column(nullable = false) private int findingCount;
    @Column(nullable = false, length = 7) private String outputState;
    @Column private String error;
    @Embedded private QualityDefinitionColumns definition;

    /** Loaded like a profile's inputs: with the run, and for a whole page in one query. */
    @ElementCollection(fetch = FetchType.EAGER)
    @BatchSize(size = 200)
    @CollectionTable(name = "quality_run_input", joinColumns = @JoinColumn(name = "run_id"))
    @OrderColumn(name = "position")
    @Column(name = "time_series_id", nullable = false)
    private List<UUID> inputs = new ArrayList<>();

    protected QualityRunEntity() { }

    QualityRunEntity(UUID id, UUID profileId, String state, Instant startedAt, Instant completedAt,
                     int findingCount, String outputState, String error,
                     QualityDefinitionColumns definition, List<UUID> inputs) {
        this.id = id;
        this.profileId = profileId;
        this.state = state;
        this.startedAt = startedAt;
        this.completedAt = completedAt;
        this.findingCount = findingCount;
        this.outputState = outputState;
        this.error = error;
        this.definition = definition;
        this.inputs = new ArrayList<>(inputs);
    }

    UUID id() { return id; }
    UUID profileId() { return profileId; }
    String state() { return state; }
    Instant startedAt() { return startedAt; }
    Instant completedAt() { return completedAt; }
    int findingCount() { return findingCount; }
    String outputState() { return outputState; }
    String error() { return error; }
    QualityDefinitionColumns definition() { return definition; }
    List<UUID> inputs() { return inputs; }
}
