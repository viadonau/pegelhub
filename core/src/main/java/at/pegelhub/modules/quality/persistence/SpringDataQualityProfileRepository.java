package at.pegelhub.modules.quality.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

interface SpringDataQualityProfileRepository extends JpaRepository<QualityProfileEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select profile from QualityProfileEntity profile where profile.id = :id")
    Optional<QualityProfileEntity> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select profile from QualityProfileEntity profile
            where profile.nextRunAt <= :now
            order by profile.nextRunAt, profile.id
            limit 1
            """)
    Optional<QualityProfileEntity> findLongestDueForUpdate(@Param("now") Instant now);

    // Updates bypass loaded entities. Flushing before and clearing after keeps those from going stale.

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update QualityProfileEntity profile set profile.nextRunAt = :now
            where profile.id = :id and profile.enabled = true and profile.nextRunAt > :now
            """)
    void makeDue(@Param("id") UUID id, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update QualityProfileEntity profile set profile.nextRunAt = :nextRunAt where profile.id = :id")
    void scheduleNextRun(@Param("id") UUID id, @Param("nextRunAt") Instant nextRunAt);
}
