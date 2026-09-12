# MQTT Integration Scope and Evidence

## Origin

The user requested that the deferred MQ/MQTT connector receive the same clean
integration treatment as task "Finish deferred QA and messaging", without
duplicating or disturbing that agent's work. The other task explicitly excludes
MQTT. This is a scoped interpretation of that conversation, not a new product
requirements document.

## Boundaries

- Base `feature/mqtt-connector-integration` on `caa4921` (the then-current
  `origin/main`) in a separate worktree.
- Import only `connectors/mqtt-connector` from deferred snapshot `0693070`.
- Keep the existing EDIS ingestion and optional relay behavior independently
  deployable. Do not add QA/Messaging or merge the superseded deferred branch.
- Reuse PH's shared Core client, OAuth actor/audience/role contracts, Java/Boot
  baseline, local Keycloak conventions, frontend toolchain, and image workflow.
- Fix delivery loss, validation, login, configuration, and packaging gaps found
  in that imported implementation. Keep live configuration explicitly volatile.
- Verify with backend/API tests, a disposable real MQTT broker, frontend checks,
  desktop/mobile browser workflows, and packaged-image smoke checks.

## Evidence Commands

```bash
mvn -B -ntp -pl connectors/mqtt-connector/backend -am -Pintegration verify
mvn -B -ntp -Pintegration clean verify
cd connectors/mqtt-connector/frontend
npm run check
npm run test:browser
npm run build
npm audit
```

From the repository root:

```bash
docker build -f connectors/mqtt-connector/Dockerfile -t pegelhub-mqtt:integration .
connectors/mqtt-connector/tests/image-smoke.sh pegelhub-mqtt:integration
docker compose -f connectors/mqtt-connector/compose.yaml config --quiet
deploy/single-host/tests/keycloak-static-test.sh
```

The MQTT integration suite uses Spring Boot-managed Testcontainers, including
support for the local Docker 29 engine.

## Review and Packaged Login

Independent standards and scope reviews found three issues, all corrected before
completion: missing EDIS series identifiers could cause endless redelivery,
water-level units did not enforce the canonical Core contract, and Spring denied
the console's brand image. Regression checks cover these cases.

A separate local Keycloak 26.2 realm also verified the packaged console's real
PKCE login, authenticated configuration updates, all four settings views, and
desktop/mobile layouts. A preview-only admin user was added to that disposable
realm, not the checked-in import. The existing monitoring user is denied admin
access, and the MQTT service client's real token contains only
`measurement:write` and cannot access the configuration API.

No production EDIS broker, production Core instance, deployment credentials,
shared local stack, or other task's worktree is changed by these checks.
