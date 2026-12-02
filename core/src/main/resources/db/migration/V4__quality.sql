-- Columns hold what SQL filters, joins, sorts on or enforces; jsonb holds documents whose shape Java owns.

-- A profile writes as its own internal connector with the same id. JPA inserts that connector only when the
-- transaction flushes, so the reference is checked at commit. A disabled profile has no next run.
create table quality_profile (
    id uuid primary key references connector(id) on delete restrict deferrable initially deferred,
    name varchar(200) not null,
    enabled boolean not null,
    next_run_at timestamptz,
    definition jsonb not null,
    constraint ck_quality_profile_schedule check (enabled = (next_run_at is not null))
);
create unique index uk_quality_profile_name on quality_profile(lower(name));

-- Finished runs, each with a copy of the definition it evaluated.
create table quality_run (
    id uuid primary key,
    profile_id uuid not null references quality_profile(id) on delete restrict,
    definition jsonb not null,
    state varchar(10) not null,
    started_at timestamptz not null,
    completed_at timestamptz not null,
    finding_count integer not null,
    output_state varchar(7) not null,
    error text,
    constraint ck_quality_run_state check (state in ('PASSED', 'FINDINGS', 'INCOMPLETE', 'ERROR')),
    constraint ck_quality_run_output_state check (output_state in ('NONE', 'WRITTEN', 'FAILED')),
    constraint ck_quality_run_error check ((error is not null) = (state = 'ERROR' or output_state = 'FAILED'))
);
create index ix_quality_run_history on quality_run(started_at desc, id);
create index ix_quality_run_profile on quality_run(profile_id, started_at desc, id);

-- The first findings of a run, in evaluation order.
create table quality_finding (
    run_id uuid not null references quality_run(id) on delete cascade,
    ordinal smallint not null,
    finding jsonb not null,
    primary key (run_id, ordinal)
);

-- Spans of consecutive runs with one state. The open row is the profile's current condition; closed rows are
-- its history and outlive the runs that produced them.
create table quality_condition_period (
    id bigint generated always as identity primary key,
    profile_id uuid not null references quality_profile(id) on delete restrict,
    state varchar(7) not null,
    started_at timestamptz not null,
    evaluated_at timestamptz not null,
    ended_at timestamptz,
    summary text not null,
    constraint ck_quality_condition_period_state check (state in ('OK', 'WARN', 'UNKNOWN', 'CRIT'))
);
create unique index uk_quality_condition_period_open on quality_condition_period(profile_id) where ended_at is null;
create index ix_quality_condition_period_profile on quality_condition_period(profile_id, started_at desc, id desc);
