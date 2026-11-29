# MQTT Connector

The MQTT connector subscribes to an EDIS MQTT broker, translates EDIS
`Wasserstand` (water-level) messages into Core measurements, and writes them to
Core. It supports input into Core only: it never publishes to the broker or
reads from Core.

## Build and Test

Use JDK 21 and Maven 3.9, and Docker for the integration tests and the image
build. Run from the repository root:

```bash
mvn -B -ntp -pl connectors/mqtt-connector -am test
mvn -B -ntp -pl connectors/mqtt-connector -am -Pintegration verify
scripts/build-connector-image.sh mqtt-connector
```

The `integration` profile starts a disposable Mosquitto broker with
Testcontainers and a loopback Core and token endpoint. It covers authenticated
writes, redelivery after a failed Core write, messages queued while the
connector was stopped, and skipped malformed input. It does not contact EDIS or
the local PegelHub stack. The image build skips tests.

## Configure

The first command-line argument selects the configuration directory; containers
default to `/app/config`. The directory must contain `connector.yaml` and at
least one mapping YAML file. Use [`examples/config/`](examples/config/) as the
schema reference. Configuration is loaded once at startup; restart after editing
it. YAML does not expand environment variables.

Create a private working copy outside the repository:

```bash
CONFIG_ROOT="${XDG_CONFIG_HOME:-$HOME/.config}/pegelhub"
install -d -m 700 "$CONFIG_ROOT"
test -d "$CONFIG_ROOT/mqtt-connector" || \
  cp -R connectors/mqtt-connector/examples/config "$CONFIG_ROOT/mqtt-connector"
chmod 700 "$CONFIG_ROOT/mqtt-connector"
chmod 600 "$CONFIG_ROOT/mqtt-connector/connector.yaml"
```

| Configuration key | Meaning |
| --- | --- |
| `core.baseUrl` | Core application root URL, with a trailing `/` |
| `core.authentication` | `tokenUrl`, `clientId`, and `clientSecret` for client-credentials access |
| `mqtt.server.host`, `mqtt.server.port` | Broker hostname or IP address and port, usually `8883` with TLS and `1883` without |
| `mqtt.server.tls` | Optional; `true` connects with TLS and verifies the broker hostname. Defaults to `false` |
| `mqtt.server.authentication` | Optional `username` and `password`; omit it for brokers that allow anonymous clients |
| `mqtt.clientId` | Identifies the broker session. Keep it stable and unique per instance |
| `mqtt.qos` | Optional subscription QoS `0` or `1`; defaults to `1`. QoS 2 is not supported; see [Delivery Behavior](#delivery-behavior) |
| `mqtt.topics` | List of topic filters; `+` and `#` wildcards are allowed |
| `mappings.directory` | Mapping directory relative to the config root; defaults to `mappings` |

TLS uses the JVM trust store. Add a private CA through the
[shared container entrypoint](../../docker/README.md) rather than disabling
verification.

Each mapping connects one EDIS time series, the `timeseries.uuid` in the
payload, to one Core time series:

```yaml
edisTimeSeriesId: "edis-timeseries-uuid"
timeSeriesId: "11111111-1111-1111-1111-111111111111"
direction: "external-to-core"
```

Only `external-to-core` is accepted, and mappings are one to one: each EDIS
time series and each Core time series may appear in only one mapping, so two
sensors never overwrite each other's values. The Keycloak client needs the `pegelhub-core-api` audience and the
lowercase Core role `measurement:write`. It also needs the target source
assignment described in the
[library authorization prerequisites](../library/#core-authorization-prerequisites).

## EDIS Translation

The connector reads `timeseries.uuid`, `timeseries.longname`,
`timeseries.unit`, and `timeseries.measurement.{timestamp,value}` and ignores
other fields. A message becomes one Core measurement only when:

- the payload is a single JSON object with nothing after it;
- `longname` is `Wasserstand`;
- `timeseries.uuid` is mapped;
- `unit` is exactly `cm`;
- `value` is a finite number;
- `timestamp` is ISO-8601 with an offset, such as `2026-05-22T08:30:00+02:00`.
  It is stored as the equivalent UTC instant.

Assign the connector to Core `water-level` time series with source
representation `canonical`; Core derives that property's unit as centimetres.
The source and target must use the same gauge datum. No datum or unit
conversion is performed, so other units, including metres above Adriatic, are
ignored. See [the metadata contract](../../docs/adr/0010-operational-metadata-catalog.md).

Other messages are acknowledged and skipped, so the broker does not redeliver
them. This covers other parameters, unmapped series, other units, malformed
JSON or content after the JSON object, payloads that are empty or larger than
1 MB, and retained messages (see [Delivery Behavior](#delivery-behavior)).
Problems with a mapped series are logged as warnings. Unmapped series are
logged only at `DEBUG`.

## Delivery Behavior

The connector connects with a persistent broker session (`cleanSession=false`)
under `mqtt.clientId`. It acknowledges a message only after Core accepts the
write. If a Core write fails, the connector logs `Core write failed`, closes
the connection without acknowledging, reconnects after 10 seconds, and the
broker delivers the message again. A failed initial connection or a lost
connection is retried the same way.

Delivery is at least once:

- **Restarts.** While the connector is stopped, the broker queues messages for
  the session and delivers them on the next connect. How long, and how many, is
  set by the broker's session expiry and queue limits, not by the connector.
- **Duplicates.** A message whose acknowledgement was lost is delivered again.
  A repeated write by the same connector for the same time series and timestamp
  overwrites the stored value with the same value.
- **No QoS 2.** Paho's in-flight state is kept in memory because the connector
  runner mounts no writable volume. A QoS 2 message interrupted by a restart
  cannot be resumed and would be lost, so subscriptions are limited to QoS 1.
- **Retained messages.** Every subscribe makes the broker resend each topic's
  retained message. That replay can be older than a correction received since,
  so deliveries flagged as retained are skipped. New readings, including those
  queued while the connector was stopped, arrive through the stored
  subscription and are not affected. On the very first connect, the latest
  retained reading is therefore not written.
- **Head-of-line blocking.** Messages are processed in order. A write that Core
  keeps rejecting, for example a missing source assignment, holds back later
  messages until the cause is fixed.
- **QoS 0.** Messages published with QoS 0, subscribed with `qos: 0`, or on a
  filter the broker granted only QoS 0, can still be lost. Refused and
  downgraded filters are logged as warnings at each connect.
- **Client ids.** Two instances with the same `mqtt.clientId` disconnect each
  other.

Removing a topic from `mqtt.topics` does not remove the subscription already
stored in the broker session. Messages on topics that are no longer configured
are acknowledged and ignored. To remove such a subscription for good, change
`mqtt.clientId` or clear the session on the broker.

## Run the Image

Provide a prepared configuration directory with the Core, Keycloak, and broker
endpoints reachable from the container:

```bash
CONFIG_DIR="${XDG_CONFIG_HOME:-$HOME/.config}/pegelhub/mqtt-connector"
docker run --rm \
  -v "${CONFIG_DIR}:/app/config:ro" \
  pegelhub-mqtt-connector:local
```

For Compose-based deployments, use the
[shared connector runner](../../deploy/connector/). The local Keycloak realm
includes the `local-mqtt-connector` client for development; see
[local Keycloak development](../../core/docs/keycloak-local-dev.md).

## Troubleshooting

| Symptom | Check |
| --- | --- |
| `MQTT broker ... unavailable` | Broker host, port, TLS setting and trust, credentials, and broker ACLs for the topic filters |
| `refused subscription` or `granted only QoS 0` | Broker ACLs and QoS limits for that topic filter |
| Repeated `Core write failed` | The Core status in that line: `403` usually means a missing source assignment or role, `503` that Core is unavailable. Later messages wait until it succeeds |
| No measurements arrive | Topic filters, a mapping for each `timeseries.uuid`, `cm` unit, and `DEBUG` logs for skipped series |
| Connection flaps between two hosts | Give each instance its own `mqtt.clientId` |
