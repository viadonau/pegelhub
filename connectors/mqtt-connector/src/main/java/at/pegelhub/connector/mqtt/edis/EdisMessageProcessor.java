package at.pegelhub.connector.mqtt.edis;

import at.pegelhub.lib.PegelHubClient;
import at.pegelhub.lib.model.Measurement;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Translates EDIS water-level messages into Core measurements.
 *
 * <p>Payloads that can never succeed (malformed, unsupported, or unmapped) are skipped so the broker
 * does not redeliver them forever. Core write failures propagate to the caller, so the MQTT delivery
 * is not acknowledged and the broker delivers it again.
 */
public final class EdisMessageProcessor {
    static final int MAX_PAYLOAD_BYTES = 1_048_576;
    private static final String WATER_LEVEL = "Wasserstand";
    private static final String CANONICAL_UNIT = "cm";
    private static final Logger LOG = LoggerFactory.getLogger(EdisMessageProcessor.class);

    // One message carries one reading; trailing content would otherwise be ignored silently.
    private final ObjectMapper json = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final Map<String, UUID> timeSeriesByEdisId;
    private final PegelHubClient core;

    public EdisMessageProcessor(Map<String, UUID> timeSeriesByEdisId, PegelHubClient core) {
        this.timeSeriesByEdisId = Map.copyOf(timeSeriesByEdisId);
        this.core = Objects.requireNonNull(core, "core");
    }

    public void process(byte[] payload) {
        Optional<Measurement> measurement = decodeWaterLevel(payload).flatMap(this::toMeasurement);
        if (measurement.isEmpty()) {
            return;
        }
        send(measurement.get());
    }

    private void send(Measurement measurement) {
        try {
            core.sendMeasurements(List.of(measurement));
        } catch (RuntimeException e) {
            // Rethrown so the MQTT message stays unacknowledged; Paho then only logs a lost connection.
            LOG.warn("Core write failed for time series {} at {} ({}); the broker redelivers it after reconnect",
                    measurement.getTimeSeriesId(), measurement.getObservedAt(), e.toString());
            throw e;
        }
        LOG.debug("Forwarded measurement for Core time series {} at {}",
                measurement.getTimeSeriesId(), measurement.getObservedAt());
    }

    /** Parses the payload and keeps only water-level series; other parameters are skipped silently. */
    private Optional<EdisMessage.Timeseries> decodeWaterLevel(byte[] payload) {
        if (payload == null || payload.length == 0 || payload.length > MAX_PAYLOAD_BYTES) {
            LOG.warn("Skipping EDIS payload with unsupported size {} bytes", payload == null ? 0 : payload.length);
            return Optional.empty();
        }
        EdisMessage message;
        try {
            message = json.readValue(payload, EdisMessage.class);
        } catch (Exception e) {
            LOG.warn("Skipping malformed EDIS payload ({} bytes)", payload.length);
            return Optional.empty();
        }
        // A JSON "null" payload parses to a null message.
        return Optional.ofNullable(message)
                .map(EdisMessage::timeseries)
                .filter(series -> WATER_LEVEL.equals(series.longname()));
    }

    /** Validates a mapped water-level sample; problems are logged and the sample is skipped. */
    private Optional<Measurement> toMeasurement(EdisMessage.Timeseries series) {
        if (series.uuid() == null || series.uuid().isBlank()) {
            LOG.warn("Skipping EDIS water level without a time-series id");
            return Optional.empty();
        }
        UUID timeSeriesId = timeSeriesByEdisId.get(series.uuid());
        if (timeSeriesId == null) {
            // Expected for every series the broker sends that this instance does not import.
            LOG.debug("Skipping unmapped EDIS time series {}", series.uuid());
            return Optional.empty();
        }
        if (!CANONICAL_UNIT.equals(series.unit())) {
            LOG.warn("Skipping EDIS time series {}: unit must be cm", series.uuid());
            return Optional.empty();
        }
        EdisMessage.Sample sample = series.measurement();
        if (sample == null || sample.value() == null || !Double.isFinite(sample.value())) {
            LOG.warn("Skipping EDIS time series {}: missing or non-finite value", series.uuid());
            return Optional.empty();
        }
        Optional<Instant> observedAt = parseTimestamp(sample.timestamp());
        if (observedAt.isEmpty()) {
            LOG.warn("Skipping EDIS time series {}: timestamp must be ISO-8601 with an offset", series.uuid());
            return Optional.empty();
        }
        return Optional.of(new Measurement(timeSeriesId, observedAt.get(), sample.value()));
    }

    /** Accepts only timestamps with an explicit offset, so a reading is never shifted by a guessed zone. */
    private static Optional<Instant> parseTimestamp(String timestamp) {
        if (timestamp == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(OffsetDateTime.parse(timestamp).toInstant());
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }
}
