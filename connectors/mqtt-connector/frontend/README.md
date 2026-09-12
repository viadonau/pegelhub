# MQTT Operator Console

Angular configuration UI for the independently deployed MQTT connector.
It uses PH's Keycloak operator login and the connector's same-origin API.

See the [connector guide](../README.md) for authentication, configuration,
runtime persistence semantics, deployment, and build/test commands.

`npm start` serves port 4205 and proxies `/api` to the backend on port 8085.
`npm run check` runs typechecking, lint, and headless unit tests;
`npm run test:browser` runs desktop/mobile login and configuration workflows.
