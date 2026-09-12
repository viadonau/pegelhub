# MQTT Connector

An independently deployable EDIS water-level connector with a PH-authenticated
operator console. It uses the shared `at.pegelhub:library` Core HTTP/OAuth client
and the repository's Java 21 / Spring Boot baseline. Spring owns the web process
and live reconfiguration; it does not launch a second standalone connector main.

MQTT is separate from the QA and Messaging modules. It ingests EDIS
`Wasserstand` samples and can optionally relay accepted samples to another MQTT
broker. It does **not** poll Core or export arbitrary Core time series.

## Build and Test

From the repository root:

```bash
mvn -B -ntp -pl connectors/mqtt-connector/backend -am test
mvn -B -ntp -pl connectors/mqtt-connector/backend -am -Pintegration verify
```

The integration profile requires Docker. It starts a disposable Mosquitto
broker and a loopback HTTP Core/token endpoint, exercising real Paho delivery,
client-credentials requests, failure/restart redelivery, relay failure, and
malformed input. It does not contact EDIS or modify the shared local PH stack.

The frontend has its own npm build:

```bash
cd connectors/mqtt-connector/frontend
npm ci
npm run check
npx playwright install chromium
npm run test:browser
npm run build
```

Browser tests exercise the actual PKCE bootstrap with a test-only OIDC provider
and test configuration APIs, at desktop and mobile sizes. There is no production
authentication bypass. Root Maven checks build the backend without Node; the
optional `module-frontends` profile also builds the imported frontend POM.

## Local Development

Build the frontend and backend, then from `backend/` run:

```bash
java -jar target/app.jar
```

The console is at `http://localhost:8085`; Spring serves the sibling
`frontend/dist` directory. For Angular development, run `npm start` in
`frontend/` and open `http://localhost:4205`. Its API proxy targets port 8085.

The local realm import includes `pegelhub-mqtt-frontend` and the
`mqtt-connector` service account. Existing Keycloak realms are not changed by
editing that import file: add these clients and scope mappings explicitly, or
initialize a fresh local realm. Do not reset a shared realm just for this console.

## Authentication

All `/api/config/**` reads, JSON updates, and YAML uploads require a JWT with:

- the configured issuer and `pegelhub-core-api` audience;
- `pegelhub_actor_type: USER`;
- `resource_access.pegelhub-core-api.roles` containing `system:admin`.

Service-account tokens cannot configure the connector, even with an admin role.
The browser uses Authorization Code with PKCE through `keycloak-js`.
Only health, static assets, and `/api/auth/config` are public.

Configuration GET responses redact broker passwords and the Core client secret.
A blank password preserves the previous one only for the same broker, client,
username, and TLS mode. A blank Core secret preserves the previous one only for
the same Core URL, token URL, and client ID. Supply new credentials when changing
those identities. Deployment YAML always needs complete Core credentials.

Core writes use a separate confidential client with `measurement:write`,
the Core audience, and `pegelhub_actor_type: CLIENT`. In Core, register an active
Connector with the same Keycloak client ID and assign it as the source of every
mapped time series. The station/measuring-point/time-series hierarchy must be
active. See the [shared client prerequisites](../library/#core-authorization-prerequisites).

## Configuration

Defaults are deliberately local and paused: `mqtt.auto-start: false`, outbound
relay disabled, and an example topic/mapping that must be replaced before use.
No public EDIS connection is made by default.

Four files under [backend/config](backend/config/) override classpath defaults.
Select another directory with `CONNECTOR_CONFIG_DIR`:

| File | Root | Purpose |
| --- | --- | --- |
| `mqtt-broker.yml` | `mqtt` | Inbound endpoint, credentials, QoS, TLS, enablement |
| `mqtt-topics.yml` | `mqtt-topics` | Nonempty MQTT subscription filters |
| `mqtt-outbound-broker.yml` | `mqtt.outbound` | Optional relay endpoint and QoS |
| `pegelhub-core.yml` | `pegelhub.core` | Core client credentials and EDIS-to-Core UUID mappings |

YAML uploads accept these wrapped deployment files or the bare section, using
kebab-case field names. JSON uses camelCase. Invalid settings, empty mappings,
malformed topic filters, invalid ports/QoS/intervals, and duplicate YAML keys
are rejected without replacing the current settings. Uploads are limited to 1 MB.

`delay-interval` is the broker **reconnection retry interval in seconds**,
not a measurement sampling interval. Inbound and outbound connections must use
different client IDs when they share a broker. `auto-start: false` pauses both
directions, including after runtime configuration updates.

The console changes **in-memory configuration only**. Persist approved settings
in deployment YAML/environment before restarting. Broker updates restart the
connections; Core updates replace the HTTP client on its next write.

Every desired EDIS `timeseries.uuid` must map to an existing Core time-series UUID.
Only `Wasserstand` samples explicitly labelled `cm` are accepted. Assign this
connector to Core `water-level` time series with source representation
`canonical`; Core derives that property's unit as centimetres. The source and
target must use the same gauge datum. No datum or unit conversion is performed,
and missing/other units (including metres-above-Adria) are ignored. See
[the metadata contract](../../docs/adr/0010-operational-metadata-catalog.md).
Offsets are normalized to an `Instant`; relays use ISO-8601 UTC strings.

## Delivery Semantics

The connector processes each inbound message synchronously before returning from
[Paho's message callback](https://eclipse.dev/paho/files/javadoc/org/eclipse/paho/client/mqttv3/MqttCallback.html).
It acknowledges only after Core accepts the measurement and, when enabled, the
outbound broker accepts the relay. It does not drain and discard an in-memory
queue on failure.

QoS 1/2 delivery failures close the inbound connection. The lifecycle retries,
including initial connection failures, using a persistent broker session and
file-backed Paho state under `MQTT_DATA_DIR` (default `./data`). Keep that
directory, the broker address, and the inbound client ID stable across restarts.
The broker must support persistent sessions and retain its queued messages.

Delivery is **at least once**, not a transaction across Core and both brokers.
A relay failure can repeat a Core write; Core identifies the same observation by
time-series UUID and timestamp. Relay consumers must tolerate duplicates.
Broker queue limits/retention and QoS 0 publishers can still lose data.

Unsupported, malformed, incomplete, non-finite, oversized (>1 MB), and unmapped
samples are deliberately ignored rather than retried forever. Old subscriptions
are removed during an in-process topic change; incoming messages are also checked
against the current filters. A broker session left by a different configuration
may need administrative subscription cleanup.

## Container

From the repository root:

```bash
docker build -f connectors/mqtt-connector/Dockerfile -t pegelhub-mqtt:local .
connectors/mqtt-connector/tests/image-smoke.sh pegelhub-mqtt:local
docker compose -f connectors/mqtt-connector/compose.yaml up --build -d
```

The image runs as UID/GID 10001, uses the shared Java CA-trust entrypoint, and
serves the built console alongside its API. The Compose example publishes only
`127.0.0.1:8085`, mounts configuration read-only, and persists `/app/data`.
Use a TLS reverse proxy and explicit production Keycloak URLs/redirect origins
for remote access. Replace all local-only example credentials.

Relevant environment variables are documented directly in the four configuration
files and Compose example. `KEYCLOAK_URL`, `KEYCLOAK_REALM`,
`KEYCLOAK_ISSUER_URI`, and `KEYCLOAK_BROWSER_CLIENT_ID` control console login.
`MODULE_FRONTEND_DIR` selects a built console directory.

`/actuator/health/liveness` reports process health.
`/actuator/health/readiness` includes configured broker connectivity; a paused
connector is healthy. Neither endpoint is a guarantee that Core writes are
authorized or that measurements are flowing. Broker/Core delivery failures are
logged without credentials or complete incoming payloads.

The repository image matrix publishes `pegelhub-mqtt-connector` with the other
connector images. This branch does not provision or deploy a production instance.
