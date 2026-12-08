# Quality Assurance

Quality assurance (QA) is a Core module that checks time series for implausible
values. A **profile** names input series and rules, a **run** evaluates them on
a schedule, and the profile's **condition** sums up its latest run for site
monitoring. QA is advisory: ingestion and ordinary reads never wait for it, and
it never changes a measurement. Operators use German screens in the frontend.
[ADR 0013](../../docs/adr/0013-integrate-quality-assurance-into-core.md) records
the design and its known limitations.

```mermaid
flowchart LR
    measurements[("Measurements<br/>InfluxDB")]
    subgraph qa["QA module in Core"]
        profile["Profile<br/>inputs, rules, window, interval"]
        run["Run<br/>evaluates the window"]
        findings["Findings<br/>one per violation"]
        condition["Condition<br/>OK, WARN, UNKNOWN or CRIT"]
    end
    status["Status contract<br/>/actuator/pegelhub"]
    monitoring["Checkmk or another poller"]
    pages["Frontend QA pages"]

    profile -->|"due every interval"| run
    measurements -->|"input window"| run
    run -->|"stored with the run"| findings
    run -->|"mean of the inputs,<br/>only without findings"| measurements
    run -->|"the latest run decides"| condition
    condition --> status
    status -->|"polled"| monitoring
    condition --> pages
    findings --> pages
```

## Enable QA

Create profiles first, then set `PEGELHUB_QUALITY_ENABLED=true` and restart
Core. Enable QA on only one Core per database, because nothing coordinates
several workers. Each profile also has its own switch.

| Property | Default |
| --- | --- |
| `pegelhub.quality.enabled` | `false` |
| `pegelhub.quality.run-retention-days` | 30 (runs with their findings) |
| `pegelhub.quality.condition-retention-days` | 730 (closed condition periods) |

## Profiles and Runs

A profile checks 1 to 100 input series that measure the same property. Every
interval (up to one day) it evaluates a window of recent values (up to seven
days) in canonical units, whatever representation the connectors send.

One worker runs one profile at a time. Starting a run schedules the next one an
interval later, and missed runs are not made up for. Edits are possible at any
time; they keep the schedule, including a requested run, unless they enable
the profile or change its interval. A run in progress finishes with the
definition it started with.

A run is saved once it has finished, with a copy of the definition it evaluated,
and never changes afterwards. If Core stops during a run, that run is lost and
the profile runs again at its next interval.

| Run | Meaning |
| --- | --- |
| PASSED | No findings |
| FINDINGS | At least one rule was violated |
| INCOMPLETE | An input had no values or contradicting ones (a DATA finding) |
| ERROR | The inputs could not be read, or they held more than 100,000 values |

| Output | Meaning |
| --- | --- |
| NONE | No output is configured, or the run produced no value (see [Derived Output](#derived-output)) |
| WRITTEN | The derived value was written |
| FAILED | Writing failed; the run keeps the reason |

A run stores its first 100 findings; `findingCount` is the full number.

## Rules

Thresholds are in the canonical unit of the inputs' observed property.

| Rule | Finding | Condition |
| --- | --- | --- |
| RANGE | Every value outside the inclusive minimum and maximum | CRIT |
| JUMP | The first step between neighbouring values above the threshold, per input | CRIT |
| DEVIATION | Inputs that differ by more than the threshold at the same time | CRIT |
| FROZEN | An input whose latest values stayed within 0.001 for the configured duration | WARN |
| DATA | Not configurable: an input without values, one with different values for the same time, or a DEVIATION rule without any common time | UNKNOWN |

Two writers can store a value for the same time, for example around a connector
handover. Equal values count once. Different values make the input ambiguous, so
QA reports it instead of picking one.

## Conditions

Each enabled profile has one condition, which is what monitoring should watch.
The most urgent finding of the latest run decides it, so missing input never
hides a confirmed violation:

```mermaid
flowchart TD
    finished["Run finished"] --> readable{"Inputs read<br/>and evaluated?"}
    readable -->|"no"| unknown["UNKNOWN"]
    readable -->|"yes"| critical{"RANGE, JUMP or<br/>DEVIATION finding?"}
    critical -->|"yes"| crit["CRIT"]
    critical -->|"no"| data{"DATA finding?"}
    data -->|"yes"| unknown
    data -->|"no"| frozen{"FROZEN finding?"}
    frozen -->|"yes"| warn["WARN"]
    frozen -->|"no"| ok["OK"]
```

Monitoring also sees UNKNOWN while no run has finished yet, while QA is
switched off, and once the latest evaluation is older than three intervals plus
two minutes. A single bad value keeps its condition until it leaves the window.

Conditions are stored as periods, so a persistent problem is one condition
rather than one alert per run. `since` changes only when a new period starts:

```mermaid
stateDiagram-v2
    direction LR
    [*] --> Open: a run finishes
    Open --> Open: same state
    Open --> Closed: other state, gap,<br/>disabled or redefined
    Closed --> [*]: retention ends
```

The run that closes a period opens the next one. A gap means no run finished for
three intervals plus two minutes; the period then ends at its last evaluation,
so an outage shows as a gap in the history. Disabling or redefining a profile
ends its period, renaming does not.

## Derived Output

A profile can write the mean of its inputs' latest values to an output series.
It writes only if those values share one time and the run has no finding at
all, and it never falls back to fewer inputs.

Each profile writes as its own internal connector: type `internal`, the same ID
as the profile, and no Keycloak client. Choosing an output makes that connector
the source of the series, which must have no other source and contain no other
source's measurements. Prefer a newly created series. After a transport failure
the value may still have been stored; writing the same time again replaces it.

## Storage

`V4__quality.sql` creates the tables and describes every table and the
less obvious columns with `comment on`, so `\d+ quality_run` in `psql` shows
them too. Core maps them with JPA like its other metadata. Every
`time_series_id` and `output_time_series_id` references `time_series`.

```mermaid
erDiagram
    connector ||--o| quality_profile : "writes the output of"
    quality_profile ||--|{ quality_profile_input : "checks"
    quality_profile ||--o{ quality_run : "is evaluated by"
    quality_run ||--|{ quality_run_input : "checked"
    quality_run ||--o{ quality_finding : "found"
    quality_finding ||--|{ quality_finding_time_series : "is about"
    quality_profile ||--o{ quality_condition_period : "has"

    quality_profile {
        uuid id PK, FK "the connector's ID"
        varchar name UK
        timestamptz next_run_at "null while disabled"
        uuid output_time_series_id FK "optional"
    }
    quality_profile_input {
        uuid profile_id PK, FK
        integer position PK
        uuid time_series_id FK
    }
    quality_run {
        uuid id PK
        uuid profile_id FK
        varchar state
        varchar output_state
    }
    quality_run_input {
        uuid run_id PK, FK
        integer position PK
        uuid time_series_id FK
    }
    quality_finding {
        uuid run_id PK, FK
        integer ordinal PK
        varchar rule
    }
    quality_finding_time_series {
        uuid run_id PK, FK
        integer ordinal PK, FK
        integer position PK
        uuid time_series_id FK
    }
    quality_condition_period {
        bigint id PK
        uuid profile_id FK
        varchar state
        timestamptz ended_at "null while open"
    }
```

| Table | Why it exists |
| --- | --- |
| `quality_profile` | What to check, how often and against which rules: one column per setting, so the database enforces valid combinations |
| `quality_profile_input` | The profile's input series in the order they were entered |
| `quality_run` | One finished run with its own copy of the definition columns, so its findings stay readable against the thresholds that produced them |
| `quality_run_input` | The input series of that copy |
| `quality_finding` | The evidence of a run, its first 100 findings in evaluation order |
| `quality_finding_time_series` | The series a finding is about; a deviation names several |
| `quality_condition_period` | The condition over time: the open period is the current condition, and closed ones are history that outlives the runs |

Retention deletes runs with their inputs and findings, and closed periods.
Profiles are disabled rather than deleted.

## Frontend

The **Qualität** page has two tabs. **Übersicht** shows conditions and runs to
everyone who may monitor; **Profile** is for administrators only, and
monitoring users see no tabs.

```mermaid
flowchart LR
    subgraph overview["Übersicht: /quality"]
        tiles["Zustandsübersicht<br/>profiles per state"]
        conditions["Aktueller Zustand<br/>one row per enabled profile"]
        runs["Prüfläufe<br/>newest first, 25 per page"]
    end
    runs -->|"open a run"| runPanel["Side panel: run<br/>result, output, error,<br/>checked definition, findings"]

    subgraph profiles["Profile: /quality/profiles"]
        importButton["Importieren"]
        newButton["Neues Profil"]
        row["Profile row<br/>status, next run"]
    end
    importButton -->|"POST /quality/profiles/import"| imported["New profile from a YAML file"]
    newButton --> editor["Side panel: editor<br/>name, Aktiv, inputs, output,<br/>window, interval, rules"]
    row -->|"Bearbeiten"| editor
    editor -->|"Speichern<br/>POST or PUT /quality/profiles"| saved["Profile created or updated"]
    row -->|"Jetzt prüfen<br/>POST /quality/profiles/{id}/run"| due["Profile due now"]
    row -->|"Exportieren<br/>GET /quality/profiles/{id}/export"| yaml["YAML download"]
```

| Screen | Who | Shows and does | API under `/api/v1` |
| --- | --- | --- | --- |
| Übersicht | Monitoring users and administrators | Counts per state, the current condition of each enabled profile, and the run history; a run opens in a side panel with the definition it checked and its findings, 25 per page | `GET /quality/conditions`, `/quality/runs`, `/quality/runs/{id}/findings`; series names from `GET /monitoring/time-series` |
| Profile | Administrators | All profiles with status and next run. **Neues Profil** and **Bearbeiten** open the editor, whose **Aktiv** switch enables or disables a profile. **Jetzt prüfen** requests a run, **Exportieren** downloads YAML, **Importieren** creates a profile from YAML. A warning appears while QA execution is switched off, and **Jetzt prüfen** then stays disabled | `GET /quality/status`, `/quality/profiles`, `/time-series`, `/monitoring/time-series`; `POST`, `PUT /quality/profiles`; `POST /quality/profiles/{id}/run`, `/quality/profiles/import`; `GET /quality/profiles/{id}/export` |

`QualityApiService` holds these requests; the code is under
`frontend/src/app/features/quality/`.

## Permissions

Profiles require `system:admin`. Conditions, runs and findings require the
monitoring permissions `metadata:read` and `measurement:read`, or `system:admin`.

The realm seeds allow the frontend to carry a user's `system:admin` role. For an
existing realm, add it once in the Keycloak Admin Console: under **Clients** >
`pegelhub-frontend` > **Client scopes** > `pegelhub-frontend-dedicated` >
**Scope**, assign the `pegelhub-core-api` role `system:admin`. This grants nobody
the role. Administrators must sign in again to use it.

## API

All routes are under `/api/v1/quality`; the OpenAPI document has the details.
Lists are paged with `offset` and `limit` (1 to 200, default 50).

| Route | Purpose |
| --- | --- |
| `GET`, `POST /profiles`; `GET`, `PUT /profiles/{id}` | Read and edit profiles |
| `POST /profiles/{id}/run` | Run the profile now |
| `GET /profiles/{id}/export`; `POST /profiles/import` | Exchange a profile as YAML |
| `GET /conditions` | Current condition of each enabled profile |
| `GET /conditions/history` | Condition periods, newest first |
| `GET /runs`, `/runs/{id}`, `/runs/{id}/findings` | Runs, newest first, and their findings |
| `GET /status` | Whether QA execution is switched on |

An import creates a new profile and rejects unknown fields. Series are referenced
by ID, so a profile from another environment needs its series IDs replaced.

## Status Contract

The management port (8081) serves the read-only contract `pegelhub-status/1` at
`/actuator/pegelhub`, without credentials:

```json
{
  "contract": "pegelhub-status/1",
  "source": "core",
  "generatedAt": "2026-11-28T10:15:00Z",
  "conditions": [
    {
      "id": "qa/7c2e9a1b-0d4e-4c7a-9f0e-2b1c3d4e5f60",
      "name": "Donau QA",
      "state": "WARN",
      "since": "2026-11-28T09:40:00Z",
      "evaluatedAt": "2026-11-28T10:14:30Z",
      "summary": "FROZEN: Messwert bleibt unverändert"
    }
  ]
}
```

`id` never changes, while `name` follows renames. `since` and `evaluatedAt` are
`null` if there is no current evaluation. Version 1 may gain fields; consumers
must ignore unknown ones. `/actuator/pegelhub/checkmk` renders the same
conditions for a [Checkmk local check](../../deploy/checkmk/README.md).

Only the deployment network can read the contract: the Compose files do not
publish the management port, and Caddy proxies only the API port. Do not publish
it without adding authentication. Core sends no notifications; installations
without Checkmk can poll the contract with a tool such as Uptime Kuma or Gatus,
or use the QA page.

## Rollback

Switch QA off. Derived values are ordinary connector measurements, so older Core
builds read them unchanged. Keep the internal connectors while profiles exist.
