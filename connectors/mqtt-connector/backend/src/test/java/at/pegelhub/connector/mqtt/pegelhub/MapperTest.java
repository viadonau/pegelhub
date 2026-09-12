package at.pegelhub.connector.mqtt.pegelhub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import at.pegelhub.connector.mqtt.config.PegelhubCoreProperties;
import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import at.pegelhub.connector.mqtt.edis.EdisMeasurement;
import at.pegelhub.connector.mqtt.edis.EdisMessage;
import at.pegelhub.connector.mqtt.edis.EdisTimeseries;
import at.pegelhub.connector.mqtt.edis.EdisWater;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MapperTest {

  private static final UUID CORE_ID = UUID.fromString("00000000-0000-0000-0000-000000000123");
  private final RuntimeConfig runtime = runtimeWithMapping(Map.of("edis-series", CORE_ID));
  private final EdisToWriteMeasurementMapper mapper = new EdisToWriteMeasurementMapper(runtime);

  @Test
  void mapsEdisValueTimestampAndConfiguredTimeSeries() {
    var result = mapper.map(message("edis-series"));

    assertThat(result.getTimeSeriesId()).isEqualTo(CORE_ID);
    assertThat(result.getObservedAt()).isEqualTo("2026-05-22T06:30:00Z");
    assertThat(result.getValue()).isEqualTo(153.0);
  }

  @Test
  void rejectsAnUnmappedEdisTimeSeries() {
    assertThatThrownBy(() -> mapper.map(message("unknown-series")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unknown-series");
  }

  private static EdisMessage message(String timeSeriesId) {
    return new EdisMessage(
        "station-uuid",
        "10046105",
        "INGOLSTADT LUITPOLDSTRASSE",
        "Deutschland",
        "Bayern",
        "Wasserwirtschaftsamt Ingolstadt",
        new EdisWater("DONAU"),
        new EdisTimeseries(
            timeSeriesId,
            "W",
            "Wasserstand",
            "cm",
            15.0,
            new EdisMeasurement(OffsetDateTime.parse("2026-05-22T08:30:00+02:00"), 153.0)));
  }

  private static RuntimeConfig runtimeWithMapping(Map<String, UUID> mappings) {
    RuntimeConfig runtime = new RuntimeConfig();
    runtime.setCore(
        new PegelhubCoreProperties(
            "http://localhost:8080",
            new PegelhubCoreProperties.Authentication(
                "http://localhost:8081/token", "mqtt", "secret"),
            mappings));
    return runtime;
  }
}
