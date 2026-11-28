FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21-alpine AS build
WORKDIR /workspace

COPY connectors/pom.xml connectors/pom.xml
COPY connectors/library connectors/library
COPY connectors/mqtt-connector connectors/mqtt-connector
RUN mvn -B -ntp -N -f connectors/pom.xml install
RUN mvn -B -ntp -f connectors/library/pom.xml -DskipTests install
RUN mvn -B -ntp -f connectors/mqtt-connector/pom.xml -DskipTests package

FROM amazoncorretto:21-alpine-jdk

WORKDIR /app

COPY --from=build /workspace/connectors/mqtt-connector/target/mqtt-connector.jar /app/connector.jar
COPY --from=build /workspace/connectors/mqtt-connector/target/lib/ /app/lib/
RUN mkdir -p /app/config /app/data

COPY --chmod=755 docker/java-entrypoint.sh /usr/local/bin/pegelhub-java-entrypoint

ENTRYPOINT ["/usr/local/bin/pegelhub-java-entrypoint"]
CMD ["java","-cp","/app/connector.jar:/app/lib/*","at.pegelhub.connector.mqtt.MqttConnectorApplication"]
