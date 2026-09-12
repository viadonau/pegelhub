package at.pegelhub.connector.mqtt.pegelhub;

import at.pegelhub.lib.model.Measurement;
import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import at.pegelhub.connector.mqtt.edis.EdisMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Maps EDIS messages to the current PegelHub measurement model. */
@Component
@RequiredArgsConstructor
public class EdisToWriteMeasurementMapper {

  private final RuntimeConfig runtime;

  /**
   * Maps one EDIS Wasserstand message to a Pegelhub Core write request.
   *
   * @param edisMessage EDIS message
   * @return current PegelHub measurement
   */
  public Measurement map(EdisMessage edisMessage) {
    var timeseries = edisMessage.timeseries();
    var measurement = timeseries.measurement();

    return new Measurement(
        runtime.core().coreTimeSeriesId(timeseries.uuid()),
        measurement.timestamp().toInstant(),
        measurement.value());
  }
}
