#!/usr/bin/env bash
set -euo pipefail

image="${1:?Usage: image-smoke.sh IMAGE}"
name="pegelhub-mqtt-smoke-$$"
trap 'docker rm -f "$name" >/dev/null 2>&1 || true' EXIT
docker run --detach --name "$name" --publish 127.0.0.1::8085 "$image" >/dev/null
port="$(docker port "$name" 8085/tcp)"
url="http://$port"
for attempt in {1..60}; do
  if curl --fail --silent "$url/actuator/health/liveness" >/dev/null; then break; fi
  sleep 1
done
curl --fail --silent "$url/actuator/health/readiness" >/dev/null
curl --fail --silent "$url/" | grep -q 'PegelHub MQTT Connector'
curl --fail --silent "$url/config/mqtt-broker" | grep -q '<app-root>'
test "$(curl --fail --silent --output /dev/null --write-out '%{content_type}' "$url/brand/pegelhub-logo.png")" = image/png
test "$(curl --silent --output /dev/null --write-out '%{http_code}' "$url/api/config/mqtt-broker")" = 401
test "$(docker inspect --format '{{.Config.User}}' "$name")" = pegelhub
printf 'MQTT image smoke checks passed.\n'
