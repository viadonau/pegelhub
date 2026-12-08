-- Quality assurance (QA). A profile checks time series on a schedule; each run is kept with its findings, and
-- condition periods condense the runs into the state that monitoring reports. Overview: core/docs/quality.md.

create table quality_profile (
    id uuid primary key references connector(id) on delete restrict,
    name varchar(200) not null,
    enabled boolean not null,
    next_run_at timestamptz,
    lookback_seconds integer not null,
    interval_seconds integer not null,
    output_time_series_id uuid references time_series(id) on delete restrict,
    range_min double precision,
    range_max double precision,
    jump_threshold double precision,
    frozen_seconds integer,
    max_deviation double precision,
    constraint ck_quality_profile_schedule check (enabled = (next_run_at is not null)),
    constraint ck_quality_profile_durations check (
        lookback_seconds > 0 and interval_seconds > 0 and frozen_seconds > 0 and frozen_seconds < lookback_seconds
    ),
    constraint ck_quality_profile_range check ((range_min is null) = (range_max is null) and range_min <= range_max),
    constraint ck_quality_profile_thresholds check (jump_threshold >= 0 and max_deviation >= 0)
);
create unique index uk_quality_profile_name on quality_profile(lower(name));

comment on table quality_profile is
    'What a QA profile checks, how often and against which rules. Thresholds are in the inputs'' canonical unit.';
comment on column quality_profile.id is 'Also the ID of the internal connector that writes the output.';
comment on column quality_profile.next_run_at is 'When the worker starts the next run; null while disabled.';
comment on column quality_profile.lookback_seconds is 'How far back each run reads measurements.';
comment on column quality_profile.interval_seconds is 'Time from one run to the next.';
comment on column quality_profile.output_time_series_id is
    'Receives the mean of the inputs'' latest values after each run without findings; null for none.';
comment on column quality_profile.range_min is 'RANGE rule: lowest allowed value. Null with range_max: rule off.';
comment on column quality_profile.range_max is 'RANGE rule: highest allowed value. Null with range_min: rule off.';
comment on column quality_profile.jump_threshold is
    'JUMP rule: largest allowed change between consecutive values. Null: rule off.';
comment on column quality_profile.frozen_seconds is 'FROZEN rule: how long a value may stay the same. Null: rule off.';
comment on column quality_profile.max_deviation is
    'DEVIATION rule: largest allowed spread between inputs at the same time. Null: rule off.';

create table quality_profile_input (
    profile_id uuid not null references quality_profile(id) on delete cascade,
    position integer not null,
    time_series_id uuid not null references time_series(id) on delete restrict,
    primary key (profile_id, position)
);

comment on table quality_profile_input is 'The series a profile checks, in the order they were entered.';

create table quality_run (
    id uuid primary key,
    profile_id uuid not null references quality_profile(id) on delete restrict,
    state varchar(10) not null,
    started_at timestamptz not null,
    completed_at timestamptz not null,
    finding_count integer not null,
    output_state varchar(7) not null,
    error text,
    lookback_seconds integer not null,
    interval_seconds integer not null,
    output_time_series_id uuid references time_series(id) on delete restrict,
    range_min double precision,
    range_max double precision,
    jump_threshold double precision,
    frozen_seconds integer,
    max_deviation double precision,
    constraint ck_quality_run_state check (state in ('PASSED', 'FINDINGS', 'INCOMPLETE', 'ERROR')),
    constraint ck_quality_run_output_state check (output_state in ('NONE', 'WRITTEN', 'FAILED')),
    constraint ck_quality_run_error check ((error is not null) = (state = 'ERROR' or output_state = 'FAILED'))
);
create index ix_quality_run_history on quality_run(started_at desc, id);
create index ix_quality_run_profile on quality_run(profile_id, started_at desc, id);

comment on table quality_run is
    'A finished run; it never changes. lookback_seconds to max_deviation copy the profile''s definition when '
    'the run started, so its findings can always be read against the thresholds that produced them.';
comment on column quality_run.state is
    'PASSED, FINDINGS, INCOMPLETE (an input was missing or ambiguous) or ERROR (the run failed).';
comment on column quality_run.finding_count is 'All findings, including those beyond the 100 that are stored.';
comment on column quality_run.output_state is 'NONE (no output configured or allowed), WRITTEN or FAILED.';
comment on column quality_run.error is 'Why the run or writing its output failed.';

create table quality_run_input (
    run_id uuid not null references quality_run(id) on delete cascade,
    position integer not null,
    time_series_id uuid not null references time_series(id) on delete restrict,
    primary key (run_id, position)
);

comment on table quality_run_input is 'The series a run checked: the profile''s inputs when it started.';

create table quality_finding (
    run_id uuid not null references quality_run(id) on delete cascade,
    ordinal integer not null,
    rule varchar(9) not null,
    observed_at timestamptz,
    message text not null,
    value double precision,
    previous double precision,
    min double precision,
    max double precision,
    primary key (run_id, ordinal),
    constraint ck_quality_finding_rule check (rule in ('RANGE', 'JUMP', 'DEVIATION', 'DATA', 'FROZEN'))
);

comment on table quality_finding is
    'Evidence that a run found a rule violated. A stuck sensor can cause one finding per value, so only the '
    'first 100 of a run are stored. value to max hold the evidence; each is null where the rule has none.';
comment on column quality_finding.ordinal is 'Position in evaluation order, from 0.';
comment on column quality_finding.rule is 'The violated rule; DATA means an input had no usable values.';
comment on column quality_finding.observed_at is 'Time of the violating measurement; null if there is none.';
comment on column quality_finding.value is 'The violating value.';
comment on column quality_finding.previous is 'JUMP: the value before the jump.';
comment on column quality_finding.min is 'RANGE: the lowest allowed value. DEVIATION: the lowest compared value.';
comment on column quality_finding.max is 'RANGE: the highest allowed value. DEVIATION: the highest compared value.';

create table quality_finding_time_series (
    run_id uuid not null,
    ordinal integer not null,
    position integer not null,
    time_series_id uuid not null references time_series(id) on delete restrict,
    primary key (run_id, ordinal, position),
    foreign key (run_id, ordinal) references quality_finding(run_id, ordinal) on delete cascade
);

comment on table quality_finding_time_series is
    'The series a finding is about: one input, or the inputs that a deviation or missing overlap concerns.';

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

comment on table quality_condition_period is
    'Spans of consecutive runs with one state. The open period is the profile''s current condition, which '
    'monitoring reads; closed periods are its history and outlive the runs that produced them.';
comment on column quality_condition_period.state is 'OK, WARN, UNKNOWN or CRIT, as reported to Checkmk.';
comment on column quality_condition_period.evaluated_at is 'When the latest run of the period finished.';
comment on column quality_condition_period.ended_at is 'Null for the open period.';
comment on column quality_condition_period.summary is 'The latest run''s result in one line, as monitoring shows it.';
