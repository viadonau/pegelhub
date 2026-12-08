# PegelHub Context

PegelHub models hydrological stations, physical measuring points within those stations, the time series observed at those points, technical connectors that exchange data, and the measurements written into the time-series store.

## Language

**Connector**:
A technical client that authenticates with PegelHub and exchanges station data through a specific protocol or integration.
_Avoid_: Supplier, Taker, API key

**Internal connector**:
A connector of type `internal` that writes from inside Core, such as a QA profile with its derived series. It has no Keycloak client and never writes over HTTP; it stands in for a shared source model.
_Avoid_: Internal producer

**Data hub**:
The Core packages that store and serve metadata and measurements: stations, measuring points, time series, measurements, connectors, access and security.
_Avoid_: Core module, feature

**Module**:
An optional function module inside Core (German: Funktionsmodul) under `at.pegelhub.modules`, such as quality assurance. It builds on the data hub only through its application interfaces; the data hub never depends on it.
_Avoid_: Plugin, addon; not a name for data-hub packages

**StationOwner**:
The organization or responsibility holder for one or more stations.
_Avoid_: Contact, operator, owner contact

**Station**:
A stable hydrological site, such as a named gauge station on a water body. A Station contains one or more MeasuringPoints.
_Avoid_: Supplier, measurement source

**MeasuringPoint**:
A stable physical observation position within a Station. It groups the TimeSeries observed at the same position and owns shared gauge-location and reference metadata. A MeasuringPoint is not the replaceable sensor or device installed there.
_Avoid_: Sensor, device, measurement value, TimeSeries

**TimeSeries**:
 A single observed series at a MeasuringPoint. Its property is one of the canonical catalog values `water-level`, `water-temperature`, or `discharge`; the canonical unit is derived from that property.
_Avoid_: Datastream, channel, measurement series

**Measurement**:
A single value observed for a time series at a specific time.
_Avoid_: Observation, reading, Influx point

**Interval mean**:
A Core-calculated step-weighted time mean, available for every TimeSeries through
an explicit interval query. A Measurement remains in effect until the next Measurement.
This interpretation does not establish whether the source is healthy.

**Supported duration**:
The portion of an interval covered by retained Measurements under the step
interpretation. A complete mean requires support for the entire interval; support alone
does not certify data quality. See `docs/adr/0012-step-weighted-interval-means.md`.

**QA profile**:
A named, advisory quality check: its input TimeSeries, rules, window and interval,
and optionally an output TimeSeries. QA never blocks ingestion or reads.
_Avoid_: QA module, validation job

**Input**:
A TimeSeries that a QA profile reads. The source of a TimeSeries is the Connector
that writes it.
_Avoid_: Source, for a QA profile's TimeSeries

**Finding**:
Evidence that one QA rule was violated in a run, such as a value out of range. A
Finding never replaces or corrects a Measurement.
_Avoid_: Alarm, error

**Condition**:
A QA profile's current state (OK, WARN, UNKNOWN or CRIT), derived from its latest
run. It is what monitoring reads, and it changes once per problem rather than once
per run. See `docs/adr/0013-integrate-quality-assurance-into-core.md`.
_Avoid_: Notification, incident

**Read access**:
 An explicit Connector-to-Station or Connector-to-TimeSeries read relation. A source assignment, not a grant, authorizes measurement writes.
_Avoid_: AccessGrant, WRITE grant, token permission

**Operator**:
A trusted PegelHub user who maintains the station inventory, connector registrations, time series, and connector read-access relations.
_Avoid_: Admin, metadata manager

## Monitoring Read Model

The operator monitoring workflow is a small read model over the existing
PostgreSQL metadata services and InfluxDB measurements. It is intentionally a
same-store CQRS read module rather than a second database or a generic query
bus. Monitoring is TimeSeries-based: the catalog contains one row per
TimeSeries and detail routes address a TimeSeries ID. The read model composes
metadata and a bounded latest-measurement window into complete operator
responses; administrative metadata and raw measurement APIs remain available
for their existing clients.

Canonical observed-property values are `water-level`, `water-temperature`, and
`discharge`; unknown values are rejected. Measuring-point bank values are
`left`, `right`, or null. API input and the database schema use only those
canonical values. Source representations are `canonical` and, for water level,
`metres-above-adria`, plus `litres-per-second` for discharge. Core owns input and
requested output conversions; default reads and stored units remain canonical.
IEC requests output representations instead of maintaining a local gauge zero.
See `docs/adr/0011-core-measurement-representations.md`.
