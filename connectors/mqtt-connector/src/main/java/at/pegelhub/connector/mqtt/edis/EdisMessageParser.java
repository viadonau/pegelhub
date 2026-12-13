package at.pegelhub.connector.mqtt.edis;

import at.pegelhub.lib.model.Measurement;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads the Core measurement from an EDIS water-level message.
 *
 * <p>A message that can never be written, because it is malformed, another parameter, unmapped, or not a
 * valid reading in cm, yields nothing, and the reason is logged.
 */
public final class EdisMessageParser {
    private static final String WATER_LEVEL = "Wasserstand";
    private static final String CANONICAL_UNIT = "cm";
    private static final Logger LOG = LoggerFactory.getLogger(EdisMessageParser.class);

    // Each message is one JSON object; anything after it makes the message malformed.
    private final ObjectMapper json = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final Map<UUID, UUID> timeSeriesByEdisId;

    public EdisMessageParser(Map<UUID, UUID> timeSeriesByEdisId) {
        this.timeSeriesByEdisId = timeSeriesByEdisId;
    }

    /** Returns the measurement to write, or nothing if the message is skipped. */
    public Optional<Measurement> parse(byte[] payload) {
        return readTimeseries(payload).flatMap(this::toMeasurement);
    }

    private Optional<EdisMessage.Timeseries> readTimeseries(byte[] payload) {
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
        UUID timeSeriesId = edisId(series).map(timeSeriesByEdisId::get).orElse(null);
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

    /** Reads {@code timeseries.uuid}. Mappings use UUIDs, so an id that is not one can never be mapped. */
    private static Optional<UUID> edisId(EdisMessage.Timeseries series) {
        if (series.uuid() == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(series.uuid()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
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
}
