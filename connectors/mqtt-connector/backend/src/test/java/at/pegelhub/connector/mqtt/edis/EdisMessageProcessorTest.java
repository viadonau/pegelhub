package at.pegelhub.connector.mqtt.edis;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import at.pegelhub.connector.mqtt.config.PegelhubCoreProperties;
import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import at.pegelhub.connector.mqtt.pegelhub.EdisToWriteMeasurementMapper;
import at.pegelhub.connector.mqtt.pegelhub.PegelhubCoreClient;
import at.pegelhub.connector.mqtt.service.MqttPublisherService;
import at.pegelhub.lib.model.Measurement;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class EdisMessageProcessorTest {
  private final EdisToWriteMeasurementMapper mapper = mock(EdisToWriteMeasurementMapper.class);
  private final PegelhubCoreClient core = mock(PegelhubCoreClient.class);
  private final MqttPublisherService publisher = mock(MqttPublisherService.class);
  private final EdisMessageProcessor processor = new EdisMessageProcessor(mapper, core, publisher);
  private final Measurement measurement = new Measurement(UUID.fromString(
      "00000000-0000-0000-0000-000000000123"), Instant.parse("2026-05-22T06:30:00Z"), 153.0);

  @Test
  void forwardsThenRelaysUsingAnExplicitUtcTimestamp() {
    var message = message("Wasserstand", new EdisMeasurement(
        OffsetDateTime.parse("2026-05-22T08:30:00+02:00"), 153.0));
    when(mapper.map(message)).thenReturn(measurement);
    processor.process(message);
    var order = inOrder(core, publisher);
    order.verify(core).sendMeasurements(List.of(measurement));
    order.verify(publisher).publish("pegelhub/wasserstand/station-uuid",
        Map.of("value", 153.0, "timestamp", "2026-05-22T06:30:00Z"));
  }

  @Test
  void failsTheDeliveryWithoutRelayingWhenCoreIsUnavailable() {
    var message = message("Wasserstand", new EdisMeasurement(OffsetDateTime.now(), 153.0));
    when(mapper.map(message)).thenReturn(measurement);
    doThrow(new IllegalStateException("Core unavailable")).when(core).sendMeasurements(any());
    assertThatThrownBy(() -> processor.process(message)).isInstanceOf(IllegalStateException.class);
    verifyNoInteractions(publisher);
  }

  @Test
  void invalidAndUnsupportedMessagesNeverReachCore() {
    processor.process(null);
    processor.process(message("Durchfahrtshoehe", null));
    processor.process(message("Wasserstand", null));
    processor.process(message("Wasserstand", new EdisMeasurement(null, 153.0)));
    processor.process(message("Wasserstand", new EdisMeasurement(OffsetDateTime.now(), null)));
    processor.process(message("Wasserstand", new EdisMeasurement(OffsetDateTime.now(), Double.NaN)));
    processor.process(message("Wasserstand", new EdisMeasurement(OffsetDateTime.now(), Double.POSITIVE_INFINITY)));
    verifyNoInteractions(mapper, core, publisher);
  }

  @Test
  void unmappedTimeSeriesAreExplicitlyIgnored() {
    var message = message("Wasserstand", new EdisMeasurement(OffsetDateTime.now(), 153.0));
    when(mapper.map(message)).thenThrow(new IllegalArgumentException("Unmapped"));
    processor.process(message);
    verifyNoInteractions(core, publisher);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" "})
  void missingSeriesIdentifiersAreIgnoredWithTheRealMapper(String identifier) {
    processorWithRealMapper().process(new EdisMessage("station-uuid", "1", "Station", null, null, null, null,
        new EdisTimeseries(identifier, "W", "Wasserstand", "cm", 15.0,
            new EdisMeasurement(OffsetDateTime.now(), 153.0))));
    verifyNoInteractions(core, publisher);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"m", "mm", "m-above-adria"})
  void unsupportedOrMissingUnitsNeverReachCoreOrRelay(String unit) {
    processorWithRealMapper().process(new EdisMessage("station-uuid", "1", "Station", null, null, null, null,
        new EdisTimeseries("edis-series", "W", "Wasserstand", unit, 15.0,
            new EdisMeasurement(OffsetDateTime.now(), 153.0))));
    verifyNoInteractions(core, publisher);
  }

  private EdisMessageProcessor processorWithRealMapper() {
    var runtime = new RuntimeConfig();
    runtime.setCore(new PegelhubCoreProperties("http://localhost:8080",
        new PegelhubCoreProperties.Authentication("http://localhost:8081/token", "mqtt", "secret"),
        Map.of("edis-series", measurement.getTimeSeriesId())));
    return new EdisMessageProcessor(new EdisToWriteMeasurementMapper(runtime), core, publisher);
  }

  private static EdisMessage message(String type, EdisMeasurement sample) {
    return new EdisMessage("station-uuid", "1", "Station", null, null, null, null,
        new EdisTimeseries("edis-series", "W", type, "cm", 15.0, sample));
  }
}
