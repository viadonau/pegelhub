# MQTT Connector

The MQTT connector subscribes to an EDIS MQTT broker, translates EDIS
`Wasserstand` (water-level) messages into Core measurements, and writes them to
Core. It supports import into Core only: it never publishes to the broker or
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
Testcontainers and a loopback stub of Core and Keycloak. It covers
authenticated writes, redelivery after a failed Core write, messages queued
while the connector was stopped, retained messages, and skipped malformed
input. It does not contact EDIS or the local PegelHub stack.

The image is tagged `pegelhub-mqtt-connector:local`. The image build compiles
the application itself but skips tests, so run both commands when validating a
change.

## Configure

The first command-line argument selects the configuration directory; containers
default to `/app/config`. The directory must contain `connector.yaml` and at
least one mapping YAML file. See [`examples/config/`](examples/config/) for the
complete shape. Configuration is loaded once at startup; restart after editing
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
| `mqtt.server.tls` | `true` connects with TLS and verifies the broker hostname; `false` connects without encryption |
| `mqtt.server.authentication` | Optional `username` and `password`; omit it for brokers that accept anonymous clients |
| `mqtt.clientId` | Names the broker's persistent session. Keep it stable across restarts and unique per instance |
| `mqtt.topics` | Topic filters to subscribe to; `+` and `#` wildcards are allowed |
| `mappings.directory` | Mapping directory relative to the config root; defaults to `mappings` |

TLS uses the JVM trust store. Add a private CA through the
[shared container entrypoint](../../docker/README.md) rather than disabling
verification.

### Mappings

Each mapping connects one EDIS time series, the `timeseries.uuid` in the
payload, to one Core time series:

```yaml
edisTimeSeriesId: "edis-timeseries-uuid"
timeSeriesId: "11111111-1111-1111-1111-111111111111"
direction: "external-to-core"
```

Only `external-to-core` is accepted, and mappings are one to one: each EDIS
time series and each Core time series may appear in only one mapping, so two
sensors never overwrite each other's values.

The Keycloak client needs the `pegelhub-core-api` audience and the lowercase
Core role `measurement:write`. It also needs the target source assignment
described in the
[library authorization prerequisites](../library/#core-authorization-prerequisites).

## EDIS Translation

The connector reads `timeseries.uuid`, `timeseries.longname`, `timeseries.unit`,
and `timeseries.measurement.{timestamp,value}` and ignores other fields. A
message becomes one Core measurement only when:

- the payload is a single JSON object with nothing after it;
- `longname` is `Wasserstand`;
- `timeseries.uuid` is mapped;
- `unit` is exactly `cm`;
- `value` is a finite number;
- `timestamp` is ISO-8601 with an offset, such as `2026-05-22T08:30:00+02:00`.
  It is stored as the equivalent UTC instant.

Every other message is acknowledged and skipped, so the broker does not
redeliver it. Other parameters and unmapped series are normal and logged at
`DEBUG`; anything else is logged as a warning.

Assign the connector to Core `water-level` time series with source
representation `canonical`; Core derives that property's unit as centimetres.
The source and target must use the same gauge datum. No datum or unit
conversion is performed. See
[the metadata contract](../../docs/adr/0010-operational-metadata-catalog.md).

## Delivery Behavior

The connector connects with a persistent broker session under `mqtt.clientId`
and acknowledges a message only after Core accepts the write. If a Core write
fails, it logs `Core write failed` and closes the connection without
acknowledging, and the broker delivers the message again after the reconnect.
Lost and failed connections are retried every 10 seconds.

Delivery is at least once:

- **Restarts.** While the connector is stopped, the broker queues messages for
  the session. The broker's session expiry and queue limits, not the connector,
  decide how long and how many.
- **Duplicates.** A message whose acknowledgement was lost is delivered again. A
  repeated write by the same connector for the same time series and timestamp
  overwrites the stored value with the same value.
- **Retained messages.** Every subscribe makes the broker replay each topic's
  retained message, which can be older than a correction received since, so
  retained messages are skipped. New readings arrive through the session. On the
  very first connect, the latest retained reading is therefore not written.
- **Head-of-line blocking.** Messages are processed in order. A write that Core
  keeps rejecting, for example a missing source assignment, holds back later
  messages until the cause is fixed.
- **QoS.** Subscriptions use QoS 1. Messages published with QoS 0, or on a topic
  the broker granted only QoS 0, can be lost. QoS 2 is not supported, because it
  would need state that survives restarts and the connector runner mounts no
  writable volume.
- **Client ids.** Two instances with the same `mqtt.clientId` disconnect each
  other.

Removing a topic from `mqtt.topics` does not remove the subscription already
stored in the broker session. Only mapped series are written, so remove a
mapping to stop importing a series; to drop a stored subscription, change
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
| `MQTT connection to ... failed` | Broker host, port, TLS setting and trust, and credentials; the message names the cause |
| `MQTT broker refused the subscription to ...` | Broker ACLs for that topic filter. The connector stays connected unless every topic is refused |
| `granted only QoS 0` | The broker's QoS limit for that topic filter |
| Repeated `Core write failed` | The Core status in that line: `403` usually means a missing source assignment or role, `503` that Core is unavailable. Later messages wait until the write succeeds |
| No measurements arrive | Topic filters, a mapping for each `timeseries.uuid`, and the `cm` unit. Set `LOG_LEVEL=DEBUG` to see skipped parameters and unmapped series |
| Connection flaps between two hosts | Give each instance its own `mqtt.clientId` |
