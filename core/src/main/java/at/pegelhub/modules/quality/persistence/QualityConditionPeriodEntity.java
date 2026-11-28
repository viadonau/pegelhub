package at.pegelhub.modules.quality.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A span of runs with one state; the open period, with no end, is the profile's current condition. */
@Entity
@Table(name = "quality_condition_period")
class QualityConditionPeriodEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private UUID profileId;
    @Column(nullable = false, length = 7) private String state;
    @Column(nullable = false) private Instant startedAt;
    @Column(nullable = false) private Instant evaluatedAt;
    @Column private Instant endedAt;
    @Column(nullable = false) private String summary;

    protected QualityConditionPeriodEntity() { }

    /** Opens a period. */
    QualityConditionPeriodEntity(UUID profileId, String state, Instant startedAt, Instant evaluatedAt, String summary) {
        this.profileId = profileId;
        this.state = state;
        this.startedAt = startedAt;
        this.evaluatedAt = evaluatedAt;
        this.summary = summary;
    }

    UUID profileId() { return profileId; }
    String state() { return state; }
    Instant startedAt() { return startedAt; }
    Instant evaluatedAt() { return evaluatedAt; }
    Instant endedAt() { return endedAt; }
    String summary() { return summary; }
}
