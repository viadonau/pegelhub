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

@Entity
@Table(name = "quality_profile")
class QualityProfileEntity {
    @Id private UUID id;
    @Column(nullable = false, length = 200) private String name;
    @Column(nullable = false) private boolean enabled;
    @Column private Instant nextRunAt;
    @Embedded private QualityDefinitionColumns definition;

    /** Every use needs the inputs, so they load with the profile; a list of profiles loads them in one query. */
    @ElementCollection(fetch = FetchType.EAGER)
    @BatchSize(size = 200)
    @CollectionTable(name = "quality_profile_input", joinColumns = @JoinColumn(name = "profile_id"))
    @OrderColumn(name = "position")
    @Column(name = "time_series_id", nullable = false)
    private List<UUID> inputs = new ArrayList<>();

    protected QualityProfileEntity() { }

    QualityProfileEntity(UUID id, String name, boolean enabled, Instant nextRunAt,
                         QualityDefinitionColumns definition, List<UUID> inputs) {
        this.id = id;
        this.name = name;
        this.enabled = enabled;
        this.nextRunAt = nextRunAt;
        this.definition = definition;
        this.inputs = new ArrayList<>(inputs);
    }

    UUID id() { return id; }
    String name() { return name; }
    boolean enabled() { return enabled; }
    Instant nextRunAt() { return nextRunAt; }
    QualityDefinitionColumns definition() { return definition; }
    List<UUID> inputs() { return inputs; }
}
