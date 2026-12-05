# MQTT Connector

The MQTT connector subscribes to an EDIS MQTT broker and writes EDIS
`Wasserstand` (water-level) readings to Core. It imports only: it never
publishes to the broker or reads from Core.

```mermaid
flowchart LR
    broker["EDIS MQTT broker"]
    subgraph connector["MQTT connector"]
        subscriber["MqttSubscriber<br/>receives messages"]
        parser["EdisMessageParser<br/>checks and maps them"]
        job["MqttToCoreJob<br/>one batch per time series"]
    end
    core["PegelHub Core"]

    broker -->|"QoS 1, persistent session"| subscriber
    subscriber -->|"payload"| parser
    parser -->|"measurement"| job
    job -->|"every 10 seconds"| core
```

## Build and Test

Use JDK 21 and Maven 3.9, and Docker for the integration tests and the image
build. Run from the repository root:

```bash
mvn -B -ntp -pl connectors/mqtt-connector -am test
mvn -B -ntp -pl connectors/mqtt-connector -am -Pintegration verify
scripts/build-connector-image.sh mqtt-connector
```

The `integration` profile runs the connector against a disposable Mosquitto
broker started by Testcontainers and a loopback stub of Core and Keycloak. It
covers authenticated writes, a Core outage, a time series that Core refuses,
messages queued while the connector was stopped, retained messages, and
skipped messages. It does not contact EDIS or the local PegelHub stack.

The image is tagged `pegelhub-mqtt-connector:local`. The image build compiles
the application but skips tests, so run both commands when validating a change.

## Configure

The first command-line argument selects the configuration directory; containers
default to `/app/config`. The directory must contain `connector.yaml` and at
least one mapping file; [`examples/config/`](examples/config/) shows the
complete shape. Configuration is read once at startup, so restart after editing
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
| `mqtt.server.tls` | Required. `true` connects with TLS and verifies the broker hostname; `false` connects without encryption |
| `mqtt.server.authentication` | Optional `username` and `password`; omit it for brokers that accept anonymous clients |
| `mqtt.clientId` | Names the broker's persistent session. Keep it stable across restarts and unique per instance |
| `mqtt.topics` | Topic filters to subscribe to; `+` and `#` wildcards are allowed |
| `mappings.directory` | Mapping directory relative to the config root; defaults to `mappings` |

TLS uses the JVM trust store. Add a private CA through the
[shared container entrypoint](../../docker/README.md) rather than disabling
verification.

### Mappings

Each mapping file connects one EDIS time series, the `timeseries.uuid` in the
payload, to one Core time series:

```yaml
edisTimeSeriesId: "edis-timeseries-uuid"
timeSeriesId: "11111111-1111-1111-1111-111111111111"
direction: "external-to-core"
```

- Only `external-to-core` is accepted.
- Mappings are one to one: each EDIS time series and each Core time series may
  appear in only one mapping, so two sensors never overwrite each other's
  values.
- The Core time series must be a `water-level` series with source
  representation `canonical`; Core derives its unit, centimetres, from that.
  Source and target must use the same gauge datum, because the connector
  converts neither datum nor unit. See
  [the metadata contract](../../docs/adr/0010-operational-metadata-catalog.md).
- The Keycloak client needs the `pegelhub-core-api` audience, the lowercase
  Core role `measurement:write`, and the source assignment described in the
  [library authorization prerequisites](../library/#core-authorization-prerequisites).

## Which Messages Are Written

The connector reads `timeseries.uuid`, `timeseries.longname`, `timeseries.unit`,
and `timeseries.measurement.{timestamp,value}` and ignores all other fields. A
message becomes one Core measurement only when:

- the payload is a single JSON object with nothing after it;
- `longname` is `Wasserstand`;
- `timeseries.uuid` is mapped;
- `unit` is exactly `cm`;
- `value` is a finite number;
- `timestamp` is ISO-8601 with an offset, such as `2026-05-22T08:30:00+02:00`.
  It is stored as the equivalent UTC instant.

Every other message is skipped. Other parameters and unmapped series are normal
and logged at `DEBUG`; anything else is logged as a warning.

## Delivery Behavior

```mermaid
flowchart TD
    arrives["Message arrives"] --> retained{"Retained?"}
    retained -->|"yes"| skipped["Skipped"]
    retained -->|"no"| writable{"Writable reading?"}
    writable -->|"no"| skipped
    writable -->|"yes"| queued["Queued for its Core time series"]
    skipped --> acknowledged["Acknowledged to the broker"]
    queued --> acknowledged
    queued -.->|"next run"| write{"Core accepts the batch?"}
    write -->|"yes"| written["Written"]
    write -->|"no"| pending["Kept in memory,<br/>sent again on the next run"]
    pending -.-> write
```

A message is acknowledged as soon as it is skipped or queued; the broker does
not wait for the Core write. Every 10 seconds, a job sends the queued
measurements to Core in one batch per Core time series and logs
`Sent ... measurement(s) for time series ...` for each accepted batch.

### Core Write Failures

A batch that Core refuses or cannot receive stays in memory and is sent again,
together with newer measurements, on the next run. Other time series continue,
so one inactive time series or station does not stop the import of the
others. The first failure of a series logs
`Core write failed for time series ...` with the cause, and the first success
afterwards logs `Core write for time series ... works again`.

Pending measurements are kept only in memory, as in the IEC connector. They are
lost if the connector stops before Core accepts them, and they can grow without
a bound during a long Core outage.

### Broker Session

- **Restarts.** The connector connects with a persistent session under
  `mqtt.clientId`. While the connector is stopped, the broker queues messages
  for the session. The broker's session expiry and queue limits, not the
  connector, decide how long and how many.
- **Reconnects.** A lost or failed connection is retried every 10 seconds.
- **Duplicates.** A message whose acknowledgement was lost is delivered again. A
  repeated write by the same connector for the same time series and timestamp
  overwrites the stored value with the same value.
- **Retained messages.** Every subscribe makes the broker replay each topic's
  retained message, which can be older than a correction received since, so
  retained messages are skipped. New readings arrive through the session. On the
  very first connect, the latest retained reading is therefore not written.
- **QoS.** Subscriptions use QoS 1. Messages published with QoS 0, or on a topic
  the broker granted only QoS 0, can be lost. QoS 2 is not supported, because it
  would need state that survives restarts and the connector runner mounts no
  writable volume.
- **Client ids.** Two instances with the same `mqtt.clientId` disconnect each
  other.
- **Removed topics.** Removing a topic from `mqtt.topics` does not remove the
  subscription already stored in the broker session. Only mapped series are
  written, so remove a mapping to stop importing a series; to drop a stored
  subscription, change `mqtt.clientId` or clear the session on the broker.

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
| `Core write failed for time series ...` | The cause in that line. Status `403` usually means a missing source assignment or role, or an inactive time series, measuring point, or station; `503` or a connection error means Core is unavailable. The series is retried every 10 seconds; set `LOG_LEVEL=DEBUG` to see each retry |
| No measurements arrive | Topic filters, a mapping for each `timeseries.uuid`, and the `cm` unit. Set `LOG_LEVEL=DEBUG` to see skipped parameters and unmapped series |
| Connection flaps between two hosts | Give each instance its own `mqtt.clientId` |
