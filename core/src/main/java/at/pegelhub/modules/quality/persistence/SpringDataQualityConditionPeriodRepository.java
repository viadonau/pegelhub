package at.pegelhub.modules.quality.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface SpringDataQualityConditionPeriodRepository extends JpaRepository<QualityConditionPeriodEntity, Long> {

    Optional<QualityConditionPeriodEntity> findByProfileIdAndEndedAtIsNull(UUID profileId);

    /** The open periods of all profiles, at most one each. */
    List<QualityConditionPeriodEntity> findByEndedAtIsNull();

    @Query("""
            select period from QualityConditionPeriodEntity period
            order by period.startedAt desc, period.id desc limit :limit offset :offset
            """)
    List<QualityConditionPeriodEntity> findNewestFirst(@Param("offset") int offset, @Param("limit") int limit);

    @Query("""
            select period from QualityConditionPeriodEntity period where period.profileId = :profileId
            order by period.startedAt desc, period.id desc limit :limit offset :offset
            """)
    List<QualityConditionPeriodEntity> findNewestFirstByProfileId(
            @Param("profileId") UUID profileId, @Param("offset") int offset, @Param("limit") int limit);

    long countByProfileId(UUID profileId);

    // Updates bypass loaded entities. Flushing before and clearing after keeps those from going stale.

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update QualityConditionPeriodEntity period
            set period.evaluatedAt = :evaluatedAt, period.summary = :summary
            where period.profileId = :profileId and period.endedAt is null
            """)
    void continueOpenPeriod(
            @Param("profileId") UUID profileId,
            @Param("evaluatedAt") Instant evaluatedAt,
            @Param("summary") String summary);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update QualityConditionPeriodEntity period set period.endedAt = :endedAt
            where period.profileId = :profileId and period.endedAt is null
            """)
    void closeOpenPeriod(@Param("profileId") UUID profileId, @Param("endedAt") Instant endedAt);

    @Modifying
    @Query("delete from QualityConditionPeriodEntity period where period.endedAt < :before")
    void deleteEndedBefore(@Param("before") Instant before);
}
