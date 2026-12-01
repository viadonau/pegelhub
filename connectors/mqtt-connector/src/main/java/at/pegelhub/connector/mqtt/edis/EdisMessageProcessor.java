package at.pegelhub.connector.mqtt.edis;

import at.pegelhub.lib.PegelHubClient;
import at.pegelhub.lib.model.Measurement;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Translates EDIS water-level messages into Core measurements.
 *
 * <p>Messages that can never be written (malformed, unsupported, or unmapped) are skipped, so the broker
 * does not redeliver them forever. Core write failures are thrown, so the MQTT message stays
 * unacknowledged and the broker delivers it again.
 */
public final class EdisMessageProcessor {
    private static final String WATER_LEVEL = "Wasserstand";
    private static final String CANONICAL_UNIT = "cm";
    private static final Logger LOG = LoggerFactory.getLogger(EdisMessageProcessor.class);

    // Each message is one JSON object; anything after it makes the message malformed.
    private final ObjectMapper json = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final Map<String, UUID> timeSeriesByEdisId;
    private final PegelHubClient core;

    public EdisMessageProcessor(Map<String, UUID> timeSeriesByEdisId, PegelHubClient core) {
        this.timeSeriesByEdisId = timeSeriesByEdisId;
        this.core = core;
    }

    /** Writes the reading to Core, unless the message is skipped. */
    public void process(byte[] payload) {
        parse(payload)
                .flatMap(this::toMeasurement)
                .ifPresent(this::send);
    }

    private Optional<EdisMessage.Timeseries> parse(byte[] payload) {
        EdisMessage message;
        try {
            message = json.readValue(payload, EdisMessage.class);
        } catch (IOException e) {
            message = null;
        }
        // Jackson also reads a JSON "null" payload as a null message.
        if (message == null || message.timeseries() == null) {
            LOG.warn("Skipping malformed EDIS message ({} bytes)", payload.length);
            return Optional.empty();
        }
        return Optional.of(message.timeseries());
    }

    /** Returns the measurement to write, or nothing if any check fails. */
    private Optional<Measurement> toMeasurement(EdisMessage.Timeseries series) {
        if (!WATER_LEVEL.equals(series.longname())) {
            LOG.debug("Skipping EDIS parameter {}", series.longname());
            return Optional.empty();
        }
        UUID timeSeriesId = series.uuid() == null ? null : timeSeriesByEdisId.get(series.uuid());
        if (timeSeriesId == null) {
            // Normal: the subscribed topics usually carry more series than this connector imports.
            LOG.debug("Skipping unmapped EDIS time series {}", series.uuid());
            return Optional.empty();
        }
        if (!CANONICAL_UNIT.equals(series.unit())) {
            return skip(series, "unit is " + series.unit() + ", not cm");
        }
        EdisMessage.Sample sample = series.measurement();
        if (sample == null || sample.value() == null || !Double.isFinite(sample.value())) {
            return skip(series, "value is missing or not finite");
        }
        Optional<Instant> observedAt = parseTimestamp(sample.timestamp());
        if (observedAt.isEmpty()) {
            return skip(series, "timestamp is not ISO-8601 with an offset");
        }
        return Optional.of(new Measurement(timeSeriesId, observedAt.get(), sample.value()));
    }

    private static Optional<Measurement> skip(EdisMessage.Timeseries series, String reason) {
        LOG.warn("Skipping EDIS time series {}: {}", series.uuid(), reason);
        return Optional.empty();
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

    private void send(Measurement measurement) {
        try {
            core.sendMeasurements(List.of(measurement));
        } catch (RuntimeException e) {
            // Rethrown so Paho does not acknowledge the message. Paho itself logs only a lost connection.
            LOG.warn("Core write failed for time series {} at {} ({}); the broker redelivers it after reconnect",
                    measurement.getTimeSeriesId(), measurement.getObservedAt(), e.toString());
            throw e;
        }
        LOG.debug("Forwarded measurement for Core time series {} at {}",
                measurement.getTimeSeriesId(), measurement.getObservedAt());
    }
}
