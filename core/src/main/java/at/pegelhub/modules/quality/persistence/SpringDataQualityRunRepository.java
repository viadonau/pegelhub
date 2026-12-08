package at.pegelhub.modules.quality.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface SpringDataQualityRunRepository extends JpaRepository<QualityRunEntity, UUID> {

    @Query("select run from QualityRunEntity run order by run.startedAt desc, run.id limit :limit offset :offset")
    List<QualityRunEntity> findNewestFirst(@Param("offset") int offset, @Param("limit") int limit);

    @Query("""
            select run from QualityRunEntity run where run.profileId = :profileId
            order by run.startedAt desc, run.id limit :limit offset :offset
            """)
    List<QualityRunEntity> findNewestFirstByProfileId(
            @Param("profileId") UUID profileId, @Param("offset") int offset, @Param("limit") int limit);

    long countByProfileId(UUID profileId);

    /** The database deletes the runs' inputs and findings with them. */
    @Modifying
    @Query("delete from QualityRunEntity run where run.startedAt < :before")
    void deleteStartedBefore(@Param("before") Instant before);
}
