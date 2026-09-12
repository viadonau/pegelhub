FROM --platform=$BUILDPLATFORM node:24-alpine AS frontend
WORKDIR /frontend
COPY connectors/mqtt-connector/frontend/package*.json ./
RUN npm ci
COPY connectors/mqtt-connector/frontend/ ./
RUN npm run build

FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21-alpine AS backend
WORKDIR /workspace
COPY connectors/pom.xml connectors/pom.xml
COPY connectors/library connectors/library
COPY connectors/mqtt-connector/pom.xml connectors/mqtt-connector/pom.xml
COPY connectors/mqtt-connector/backend connectors/mqtt-connector/backend
RUN mvn -B -ntp -N -f connectors/pom.xml install
RUN mvn -B -ntp -f connectors/library/pom.xml -DskipTests install
RUN mvn -B -ntp -N -f connectors/mqtt-connector/pom.xml install
RUN mvn -B -ntp -f connectors/mqtt-connector/backend/pom.xml -DskipTests package

FROM amazoncorretto:21-alpine-jdk
WORKDIR /app
RUN addgroup -S -g 10001 pegelhub && adduser -S -u 10001 -G pegelhub pegelhub \
    && mkdir -p /app/config /app/data && chown -R pegelhub:pegelhub /app
COPY --from=backend /workspace/connectors/mqtt-connector/backend/target/app.jar /app/app.jar
COPY --from=frontend /frontend/dist/ /app/static/
COPY --chmod=755 docker/java-entrypoint.sh /usr/local/bin/pegelhub-java-entrypoint
ENV CONNECTOR_CONFIG_DIR=/app/config MODULE_FRONTEND_DIR=/app/static MQTT_DATA_DIR=/app/data
USER pegelhub
EXPOSE 8085
HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1:${SERVER_PORT:-8085}/actuator/health/liveness || exit 1
ENTRYPOINT ["/usr/local/bin/pegelhub-java-entrypoint"]
CMD ["java", "-jar", "/app/app.jar"]
