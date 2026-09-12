package at.pegelhub.connector.mqtt.edis;

import at.pegelhub.connector.mqtt.pegelhub.EdisToWriteMeasurementMapper;
import at.pegelhub.connector.mqtt.pegelhub.PegelhubCoreClient;
import at.pegelhub.connector.mqtt.service.MqttPublisherService;
import at.pegelhub.lib.model.Measurement;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Filters EDIS water levels, forwards them to Core, then optionally relays the accepted value. */
@Slf4j
@Component
@RequiredArgsConstructor
public class EdisMessageProcessor {
  private final EdisToWriteMeasurementMapper mapper;
  private final PegelhubCoreClient core;
  private final MqttPublisherService publisher;

  public void process(EdisMessage message) {
    if (message == null || message.timeseries() == null
        || !"Wasserstand".equals(message.timeseries().longname())) return;
    var sample = message.timeseries().measurement();
    if (sample == null || sample.timestamp() == null || sample.value() == null
        || !Double.isFinite(sample.value()) || message.uuid() == null
        || !message.uuid().matches("[A-Za-z0-9_-]+")
        || message.timeseries().uuid() == null || message.timeseries().uuid().isBlank()) {
      log.warn("Skipping incomplete or invalid EDIS water-level message");
      return;
    }
    if (!"cm".equals(message.timeseries().unit())) {
      log.warn("Skipping EDIS water level with unsupported unit; canonical cm is required");
      return;
    }

    Measurement measurement;
    try {
      measurement = mapper.map(message);
    } catch (IllegalArgumentException exception) {
      log.warn("Skipping EDIS measurement: {}", exception.getMessage());
      return;
    }
    core.sendMeasurements(List.of(measurement));
    publisher.publish("pegelhub/wasserstand/" + message.uuid(),
        Map.of("value", sample.value(), "timestamp", sample.timestamp().toInstant().toString()));
  }
}
