package at.pegelhub.modules.quality.persistence;

import at.pegelhub.modules.quality.domain.ConditionPeriod;
import at.pegelhub.modules.quality.domain.Finding;
import at.pegelhub.modules.quality.domain.ProfileConfig;
import at.pegelhub.modules.quality.domain.QualityCondition;
import at.pegelhub.modules.quality.domain.QualityDefinition;
import at.pegelhub.modules.quality.domain.QualityProfile;
import at.pegelhub.modules.quality.domain.QualityRun;
import at.pegelhub.modules.quality.domain.StartedRun;
import at.pegelhub.shared.api.Page;
import at.pegelhub.shared.error.NotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static java.util.Objects.requireNonNull;

/**
 * Stores QA profiles, runs, findings and condition periods. Plain SQL instead of JPA, because the tables hold
 * JSON documents and the queries lock, page and delete rows directly.
 */
@Repository
public class QualityRepository {

    /** A stuck sensor can cause one finding per value. */
    private static final int MAX_STORED_FINDINGS = 100;

    private static final String PROFILES = """
            select p.id, p.name, p.enabled, p.next_run_at, p.definition,
                c.state, c.summary, c.started_at, c.evaluated_at
            from quality_profile p
            left join quality_condition_period c on c.profile_id = p.id and c.ended_at is null
            """;

    private static final String RUNS = """
            select r.*, p.name
            from quality_run r join quality_profile p on p.id = r.profile_id
            """;

    private static final String CONDITION_PERIODS = """
            select c.*, p.name
            from quality_condition_period c join quality_profile p on p.id = c.profile_id
            """;

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public QualityRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = requireNonNull(jdbc);
        this.json = requireNonNull(json);
    }

    // Profiles

    public List<QualityProfile> profiles() {
        return jdbc.sql(PROFILES + "order by p.name, p.id")
                .query(this::toProfile)
                .list();
    }

    public QualityProfile profile(UUID id) {
        return jdbc.sql(PROFILES + "where p.id = :id")
                .param("id", id)
                .query(this::toProfile)
                .optional()
                .orElseThrow(() -> new NotFoundException("QA profile not found: " + id));
    }

    /**
     * Locks the profile until the caller's transaction ends, so an edit and a run's result apply one after the
     * other. Reading comes after locking, to see what the previous holder committed.
     */
    public QualityProfile lockProfile(UUID id) {
        jdbc.sql("select id from quality_profile where id = :id for update")
                .param("id", id)
                .query(UUID.class)
                .optional();
        return profile(id);
    }

    public void save(UUID id, ProfileConfig config, Instant nextRunAt) {
        jdbc.sql("""
                insert into quality_profile(id, name, enabled, next_run_at, definition)
                values (:id, :name, :enabled, :nextRunAt, cast(:definition as jsonb))
                on conflict (id) do update set name = excluded.name, enabled = excluded.enabled,
                    next_run_at = excluded.next_run_at, definition = excluded.definition
                """)
                .param("id", id)
                .param("name", config.name())
                .param("enabled", config.enabled())
                .param("nextRunAt", nextRunAt == null ? null : Timestamp.from(nextRunAt))
                .param("definition", json.writeValueAsString(config.definition()))
                .update();
    }

    /** Has no effect on a disabled profile. */
    public void requestRun(UUID id, Instant now) {
        jdbc.sql("update quality_profile set next_run_at = least(next_run_at, :now) where id = :id and enabled")
                .param("id", id)
                .param("now", Timestamp.from(now))
                .update();
    }

    /**
     * Starts a run of the profile that has been due longest, if any, and schedules its next one. Missed runs are
     * not made up for.
     */
    @Transactional
    public Optional<StartedRun> startDueRun(Instant now) {
        var due = jdbc.sql("""
                select id, definition from quality_profile
                where next_run_at <= :now
                order by next_run_at, id limit 1
                for update
                """)
                .param("now", Timestamp.from(now))
                .query((rs, row) -> new StartedRun(rs.getObject("id", UUID.class), definition(rs), now))
                .optional();

        due.ifPresent(run -> jdbc.sql("update quality_profile set next_run_at = :next where id = :id")
                .param("id", run.profileId())
                .param("next", Timestamp.from(now.plusSeconds(run.definition().intervalSeconds())))
                .update());
        return due;
    }

    // Runs and findings

    public void saveRun(
            StartedRun run,
            Instant completedAt,
            QualityRun.State state,
            List<Finding> findings,
            QualityRun.OutputState outputState,
            String error) {
        var id = UUID.randomUUID();
        jdbc.sql("""
                insert into quality_run(id, profile_id, definition, state, started_at, completed_at,
                    finding_count, output_state, error)
                values (:id, :profileId, cast(:definition as jsonb), :state, :startedAt, :completedAt,
                    :findingCount, :outputState, :error)
                """)
                .param("id", id)
                .param("profileId", run.profileId())
                .param("definition", json.writeValueAsString(run.definition()))
                .param("state", state.name())
                .param("startedAt", Timestamp.from(run.startedAt()))
                .param("completedAt", Timestamp.from(completedAt))
                .param("findingCount", findings.size())
                .param("outputState", outputState.name())
                .param("error", error)
                .update();
        saveFindings(id, findings);
    }

    private void saveFindings(UUID runId, List<Finding> findings) {
        var stored = findings.subList(0, Math.min(findings.size(), MAX_STORED_FINDINGS));
        jdbc.sql("""
                insert into quality_finding(run_id, ordinal, finding)
                select :runId, ordinal, finding
                from jsonb_array_elements(cast(:findings as jsonb)) with ordinality as stored(finding, ordinal)
                """)
                .param("runId", runId)
                .param("findings", json.writeValueAsString(stored))
                .update();
    }

    public QualityRun run(UUID id) {
        return jdbc.sql(RUNS + "where r.id = :id")
                .param("id", id)
                .query(this::toRun)
                .optional()
                .orElseThrow(() -> new NotFoundException("QA run not found: " + id));
    }

    /** Newest first; a null profile ID selects all profiles. */
    public Page<QualityRun> runs(UUID profileId, int offset, int limit) {
        String filter = profileId == null ? "" : "where r.profile_id = :profileId ";
        var items = jdbc.sql(RUNS + filter + "order by r.started_at desc, r.id limit :limit offset :offset")
                .param("profileId", profileId)
                .param("limit", limit)
                .param("offset", offset)
                .query(this::toRun)
                .list();
        long total = jdbc.sql("select count(*) from quality_run r " + filter)
                .param("profileId", profileId)
                .query(Long.class)
                .single();
        return new Page<>(items, offset, limit, total);
    }

    /** In evaluation order. */
    public Page<Finding> findings(UUID runId, int offset, int limit) {
        run(runId);

        var items = jdbc.sql("""
                select finding from quality_finding where run_id = :runId
                order by ordinal limit :limit offset :offset
                """)
                .param("runId", runId)
                .param("limit", limit)
                .param("offset", offset)
                .query((rs, row) -> json.readValue(rs.getString("finding"), Finding.class))
                .list();
        long total = jdbc.sql("select count(*) from quality_finding where run_id = :runId")
                .param("runId", runId)
                .query(Long.class)
                .single();
        return new Page<>(items, offset, limit, total);
    }

    /** Deletes the runs that started before the given time, with their findings. */
    public void deleteRuns(Instant before) {
        jdbc.sql("delete from quality_run where started_at < :before")
                .param("before", Timestamp.from(before))
                .update();
    }

    // Conditions

    /** Starts a new period; a previous one must have been closed. */
    public void openCondition(UUID profileId, QualityCondition condition) {
        jdbc.sql("""
                insert into quality_condition_period(profile_id, state, started_at, evaluated_at, summary)
                values (:profileId, :state, :startedAt, :evaluatedAt, :summary)
                """)
                .param("profileId", profileId)
                .param("state", condition.state().name())
                .param("startedAt", Timestamp.from(condition.since()))
                .param("evaluatedAt", Timestamp.from(condition.evaluatedAt()))
                .param("summary", condition.summary())
                .update();
    }

    /** Extends the open period to another run with the same state. */
    public void continueCondition(UUID profileId, QualityCondition condition) {
        jdbc.sql("""
                update quality_condition_period set evaluated_at = :evaluatedAt, summary = :summary
                where profile_id = :profileId and ended_at is null
                """)
                .param("profileId", profileId)
                .param("evaluatedAt", Timestamp.from(condition.evaluatedAt()))
                .param("summary", condition.summary())
                .update();
    }

    public void closeCondition(UUID profileId, Instant endedAt) {
        jdbc.sql("""
                update quality_condition_period set ended_at = :endedAt
                where profile_id = :profileId and ended_at is null
                """)
                .param("profileId", profileId)
                .param("endedAt", Timestamp.from(endedAt))
                .update();
    }

    /** Newest first; a null profile ID selects all profiles. */
    public Page<ConditionPeriod> conditionHistory(UUID profileId, int offset, int limit) {
        String filter = profileId == null ? "" : "where c.profile_id = :profileId ";
        var items = jdbc.sql(CONDITION_PERIODS + filter
                + "order by c.started_at desc, c.id desc limit :limit offset :offset")
                .param("profileId", profileId)
                .param("limit", limit)
                .param("offset", offset)
                .query(this::toConditionPeriod)
                .list();
        long total = jdbc.sql("select count(*) from quality_condition_period c " + filter)
                .param("profileId", profileId)
                .query(Long.class)
                .single();
        return new Page<>(items, offset, limit, total);
    }

    /** Deletes the periods that ended before the given time; an open period is always kept. */
    public void deleteConditionPeriods(Instant before) {
        jdbc.sql("delete from quality_condition_period where ended_at < :before")
                .param("before", Timestamp.from(before))
                .update();
    }

    // Mapping

    private QualityProfile toProfile(ResultSet rs, int row) throws SQLException {
        String state = rs.getString("state");
        var condition = state == null ? null : new QualityCondition(
                QualityCondition.State.valueOf(state),
                rs.getString("summary"),
                instant(rs, "started_at"),
                instant(rs, "evaluated_at"));

        return new QualityProfile(
                rs.getObject("id", UUID.class),
                new ProfileConfig(rs.getString("name"), rs.getBoolean("enabled"), definition(rs)),
                instant(rs, "next_run_at"),
                condition);
    }

    private QualityRun toRun(ResultSet rs, int row) throws SQLException {
        return new QualityRun(
                rs.getObject("id", UUID.class),
                rs.getObject("profile_id", UUID.class),
                rs.getString("name"),
                definition(rs),
                QualityRun.State.valueOf(rs.getString("state")),
                instant(rs, "started_at"),
                instant(rs, "completed_at"),
                rs.getInt("finding_count"),
                QualityRun.OutputState.valueOf(rs.getString("output_state")),
                rs.getString("error"));
    }

    private ConditionPeriod toConditionPeriod(ResultSet rs, int row) throws SQLException {
        return new ConditionPeriod(
                rs.getObject("profile_id", UUID.class),
                rs.getString("name"),
                QualityCondition.State.valueOf(rs.getString("state")),
                instant(rs, "started_at"),
                instant(rs, "ended_at"),
                instant(rs, "evaluated_at"),
                rs.getString("summary"));
    }

    private QualityDefinition definition(ResultSet rs) throws SQLException {
        return json.readValue(rs.getString("definition"), QualityDefinition.class);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
