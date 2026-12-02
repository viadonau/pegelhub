# PegelHub Operational Metadata Catalog

PegelHub's operational catalog is deliberately small. PostgreSQL stores the
metadata hierarchy; InfluxDB stores numeric observations. The application
services keep the write model explicit, while the monitoring module composes a
read model for the operator workflow.

```mermaid
erDiagram
    StationOwner ||--o{ Station : owns
    Station ||--o{ MeasuringPoint : contains
    MeasuringPoint ||--o{ TimeSeries : groups
    Connector o|--o{ TimeSeries : "source assignment"
    Connector ||--o{ StationReadAccess : receives
    Connector ||--o{ TimeSeriesReadAccess : receives
    TimeSeries ||--o{ Measurement : identifies
    Connector ||--o{ Measurement : submits

    StationOwner { uuid id PK string name string shortName string notes }
    Station { uuid id PK uuid ownerId FK string name string waterBody string status }
    MeasuringPoint { uuid id PK uuid stationId FK string name string status decimal position decimal pnp }
    TimeSeries { uuid id PK uuid measuringPointId FK string observedProperty string status uuid sourceConnectorId string sourceRepresentation }
    Connector { uuid id PK string name string type string keycloakClientId string status }
    Measurement { uuid timeSeriesId instant observedAt instant receivedAt decimal value uuid submittedByConnectorId }
```

## Catalog Rules

- `StationOwner` has an identity, name, optional short name, and optional notes.
- `Station` belongs to one owner and has a name, water body, and `active` or
  `inactive` status. There is no station number or free-text location.
- `MeasuringPoint` belongs to one station. Its grouped position contains an
  optional non-negative river kilometer, `left`/`right` bank, and a complete
  WGS84 coordinate pair. PNP is an exact decimal in metres above Adria.
  Water-level references are grouped by a reference-set year and require at
  least one value.
- `TimeSeries` is unique for `(measuringPointId, observedProperty)`. Its
  observed property and point are immutable. Units are derived from the
  observed-property catalog. A nullable source assignment contains a
  Connector and a compatible representation; it is the only resource-level
  write authorization.
- `Connector` is a deployed technical client with a curated type, unique
  Keycloak client ID, and shared lifecycle status. Contacts are not catalog
  resources. Type `internal` marks a writer that runs inside Core, such as a
  QA profile; it has no Keycloak client and never writes over HTTP.

## Quality Assurance

- `QualityProfile` has a name, an enabled flag and a `QualityDefinition`: input
  series, rules, window, interval and an optional output series. Inputs and
  output measure the same property. The profile writes its output as the
  internal connector with the same UUID.
- `QualityRun` is one finished evaluation with a copy of the definition it used.
  It never changes.
- `Finding` is evidence that a rule was violated in a run. It never replaces a
  measurement.
- `QualityCondition` is a profile's current state (OK, WARN, UNKNOWN or CRIT),
  saved together with the run it comes from. `ConditionPeriod` is a span of runs
  with the same state; the open one is the current condition.

See [ADR 0013](../adr/0013-integrate-quality-assurance-into-core.md) and the
[QA guide](../../core/docs/quality.md).

The observed-property catalog currently contains `water-level` (`cm`),
`water-temperature` (`Cel`), and `discharge` (`m3/s`). Only water level accepts
`metres-above-adria`; discharge additionally accepts `litres-per-second`. Core
converts both at ingestion and on explicitly represented raw/interval reads. Water
level conversion uses the current PNP. Default and monitoring reads stay canonical.
See [ADR 0011](../adr/0011-core-measurement-representations.md).

## Authorization

Spring Security enforces coarse authorities at HTTP boundaries. Application
policies then distinguish operator users from connector clients and resolve
resource relationships. A connector can read a station or time series only
through an explicit read-access table. A measurement write additionally needs
an active connector, an active Station -> MeasuringPoint -> TimeSeries path,
and a matching active source assignment. There are no WRITE access grants.

## Monitoring Read Model

`GET /api/v1/monitoring/time-series` returns one row per effectively active
TimeSeries and its latest value in a bounded window. The detail route accepts
inactive series so bookmarked operator pages remain inspectable. Both routes
resolve one window from the injected clock and use one grouped Influx query for
latest values. Every series loads chart history independently through
`/time-series/{id}/measurements/intervals` and retains raw-value inspection as an
alternate view.

Coordinates are intentionally not included in the monitoring projection yet.
German labels, formatting, relative timestamps, and reference-line presentation
remain frontend concerns.
