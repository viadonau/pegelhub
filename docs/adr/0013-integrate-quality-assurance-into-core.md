# ADR 0013: Integrate Quality Assurance into Core

## Status

Accepted, 2026-11-28.

## Decision

Quality assurance (QA) is the first **module** inside Core: an optional function
module (German: Funktionsmodul) under `at.pegelhub.modules.quality`. Core thus
has two kinds of packages: the data hub (stations, series, measurements, access,
security) and modules that build on it. Connectors remain separate deployables.

A module owns its persistence and scheduled tasks. It uses the data hub only
through its application interfaces, here `InternalConnectorService`. The data hub
never imports a module, and modules do not import each other;
`ModuleBoundariesTest` enforces this. Configuration switches a module on; its
code and tables are always present.

### Conditions

Each enabled profile has one **condition**: OK, WARN, UNKNOWN or CRIT. Each rule
leads to one of them, and the most urgent finding of the latest run decides. A
failed, missing or overdue run is UNKNOWN. Conditions are stored as **periods**,
spans of consecutive runs with the same state. The open period is the current
condition; closed ones are the long-term history and outlive their runs.

Core does not send notifications. Its only extension point for monitoring is the
read-only `pegelhub-status/1` contract on the management port. Added fields keep
the version; renamed or removed ones need `pegelhub-status/2`. Delivery is an
adapter outside PegelHub, chosen per installation: a Checkmk local check, a
poller such as Uptime Kuma or Gatus, or only the PegelHub UI.

### Runs

One worker in one Core per database runs profiles one after the other. Two Cores
with QA on one database are not supported, so nothing coordinates them. A run
reads its inputs completely or fails, writes its derived output, and is then saved
with its findings and the condition in one transaction. A saved run never
changes. A run that Core does not finish leaves no record; the profile runs again
at its next interval.

### Derived output

A profile writes its output as its own **internal connector**, a connector of
type `internal` whose ID is the profile ID. It has no Keycloak client, so it
never writes over HTTP. The output has an ordinary source assignment, and its
values carry the usual `submittedByConnectorId` tag.

This is an interim model. In the intended design every writer, external or
internal, has a row in a shared source table, and a series has one `source_id`.
`connector` then keeps only what external systems need. Every UUID stays the same.

### Persistence

QA follows Core's persistence pattern: JPA entities behind a repository
interface and its adapter, with Flyway owning the schema. Every setting has a
typed column, so the database itself rejects an incomplete range, a negative
threshold or an input that is not a series. A profile keeps its inputs in a
child table, and each run copies the definition columns and inputs. A finding
is a row with one column per kind of evidence and a child table for the series
it concerns. Deleting a run cascades to its inputs and findings. The
[QA guide](../../core/docs/quality.md#storage) shows the tables.

## Rationale

Sites differ: some run Checkmk, others have no monitoring. A transport module
inside Core would grow with every site's requirements and still could not report
the failure of its own host. Polling a state is idempotent: the next poll repairs
a lost one, recovery needs no message, and a persistent problem is one condition.
Pushed messages need persistence, retries, de-duplication and heartbeats.

Saving a run only once it has finished needs no bookkeeping for unfinished runs.
QA is advisory, so losing a run to a restart does no harm: the condition becomes
UNKNOWN if runs stay away.

Profile versions were left out: each run's copy of the definition already shows
what produced its findings. Typed columns instead of `jsonb` documents keep QA on
Core's JPA pattern and let the database check every series reference. The price
is a migration for each new rule or kind of evidence.

Profiles may read each other's outputs. A cycle is harmless: an output reuses its
inputs' time, so profiles in a cycle wait for each other and write nothing new.

## Known Limitations

- DEVIATION and derived output compare values of exactly the same time.
  Independently sampled sensors may never have one. Step-weighted interval means
  (ADR 0012) are the intended fix.
- An input counts as missing only when the whole window is empty; there is no
  freshness rule.
- One out-of-range value keeps a profile CRIT until it leaves the window. The
  condition each rule leads to comes from the original student implementation
  and has not been confirmed by a domain owner.
- A shared unit does not establish a common gauge datum.
- A connector write that was already in flight when a series lost its source can
  still land after the series became an output. Newly created series avoid this.
- The status contract has no authentication and must stay inside the deployment
  network. Remote polling needs a token first.
- If a site requires SNMP traps, a separate forwarder polls the contract and
  sends them. Core does not change for that.
