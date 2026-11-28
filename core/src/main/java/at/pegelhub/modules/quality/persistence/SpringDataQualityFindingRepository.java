package at.pegelhub.modules.quality.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

interface SpringDataQualityFindingRepository extends JpaRepository<QualityFindingEntity, QualityFindingEntity.Key> {

    @Query("""
            select finding from QualityFindingEntity finding where finding.key.runId = :runId
            order by finding.key.ordinal limit :limit offset :offset
            """)
    List<QualityFindingEntity> findInEvaluationOrder(
            @Param("runId") UUID runId, @Param("offset") int offset, @Param("limit") int limit);

    long countByKeyRunId(UUID runId);
}
