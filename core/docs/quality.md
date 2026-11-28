# Quality Assurance

Quality assurance (QA) is a Core module with German operator screens in the
frontend. It is advisory: ingestion and ordinary reads never wait for it, and
it never changes a measurement. See
[ADR 0013](../../docs/adr/0013-integrate-quality-assurance-into-core.md) for
the design and its known limitations.

## Enable QA

Create profiles first, then set `PEGELHUB_QUALITY_ENABLED=true` and restart
Core. Enable QA on only one Core per database. Each profile also has its own
switch.

| Property | Default |
| --- | --- |
| `pegelhub.quality.enabled` | `false` |
| `pegelhub.quality.run-retention-days` | 30 (runs and their findings) |
| `pegelhub.quality.condition-retention-days` | 730 (closed condition periods) |

## Profiles and Runs

A profile checks 1 to 100 input series that measure the same property. Every
interval (up to one day) it evaluates a window of recent values (up to seven
days) in canonical units, whatever representation the connectors send.

One worker runs one profile at a time. A run schedules the next one an
interval after its start, and missed runs are not made up for. Edits are
possible at any time. They keep the schedule, including a requested run, unless
they enable the profile or change its interval.

A run is saved once it has finished, with a copy of the definition it evaluated,
and never changes afterwards. If Core stops during a run, that run is lost and
the profile runs again at its next interval.

| Run | Meaning |
| --- | --- |
| PASSED | No findings |
| FINDINGS | At least one rule was violated |
| INCOMPLETE | An input had no values or contradicting ones (a DATA finding) |
| ERROR | The inputs could not be read, or they held more than 100,000 values |

A run stores its first 100 findings; `findingCount` is the full number.

## Rules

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

| Condition | When |
| --- | --- |
| CRIT | The latest run has a RANGE, JUMP or DEVIATION finding, even if an input is missing |
| UNKNOWN | The latest run has a DATA finding or failed, no run has finished yet, QA is switched off, or the last run is older than three intervals plus two minutes |
| WARN | The latest run has only FROZEN findings |
| OK | The latest run has no findings |

`since` changes only with the state, so a persistent problem is one condition
rather than one alert per run. A single bad value keeps its condition until it
leaves the window.

Conditions are stored as periods. A period ends when the state changes, the
profile is disabled or its definition changes; renaming a profile does not end
it. If evaluation stops for longer than three intervals plus two minutes, the
period ends at its last evaluation, so an outage shows as a gap.

## Derived Output

A profile can write the mean of its inputs' latest values to an output series.
It writes only if those values share one time and the run has no finding at
all, and it never falls back to fewer inputs.

Each profile writes as its own internal connector: type `internal`, the same ID
as the profile, and no Keycloak client. Choosing an output makes that connector
the source of the series, which must have no other source and contain no other
source's measurements. Prefer a newly created series.

An output that cannot be written is marked FAILED on the run. After a transport
failure the value may still have been stored; writing the same time again
replaces it.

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

The deployment Compose files do not publish the management port and Caddy
proxies only the API port, so only the deployment network can read the contract.
Do not publish it without adding authentication. Core sends no notifications.
Installations without Checkmk can poll the contract with a tool such as Uptime
Kuma or Gatus, or use the QA page.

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

| Route | Purpose |
| --- | --- |
| `GET`, `POST /profiles`; `GET`, `PUT /profiles/{id}` | Read and edit profiles |
| `POST /profiles/{id}/run` | Run the profile now |
| `GET /profiles/{id}/export`; `POST /profiles/import` | Exchange a profile as YAML |
| `GET /conditions` | Current condition of each enabled profile |
| `GET /conditions/history` | Condition periods, newest first |
| `GET /runs`, `/runs/{id}`, `/runs/{id}/findings` | Runs, newest first, and their findings |
| `GET /status` | Whether QA is switched on |

An import creates a new profile and rejects unknown fields. Series are referenced
by ID, so a profile from another environment needs its series IDs replaced.
Profiles are disabled rather than deleted.

## Rollback

Switch QA off. Derived values are ordinary connector measurements, so older Core
builds read them unchanged. Keep the internal connectors while profiles exist.
