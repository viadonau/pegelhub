package at.pegelhub.connector.mqtt.edis;

import at.pegelhub.lib.PegelHubClient;
import at.pegelhub.lib.model.Measurement;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, UUID> timeSeriesByEdisId;
    private final PegelHubClient core;

    public EdisMessageProcessor(Map<String, UUID> timeSeriesByEdisId, PegelHubClient core) {
        this.timeSeriesByEdisId = Map.copyOf(timeSeriesByEdisId);
        this.core = Objects.requireNonNull(core, "core");
    }

    public void process(byte[] payload) {
        if (payload == null || payload.length == 0 || payload.length > MAX_PAYLOAD_BYTES) {
            LOG.warn("Skipping EDIS payload with unsupported size {} bytes", payload == null ? 0 : payload.length);
            return;
        }
        EdisMessage message;
        try {
            message = json.readValue(payload, EdisMessage.class);
        } catch (Exception e) {
            LOG.warn("Skipping malformed EDIS payload ({} bytes)", payload.length);
            return;
        }

        EdisMessage.Timeseries series = message == null ? null : message.timeseries();
        if (series == null || !WATER_LEVEL.equals(series.longname())) {
            return;
        }
        if (series.uuid() == null || series.uuid().isBlank()) {
            LOG.warn("Skipping EDIS water level without a time-series id");
            return;
        }
        UUID timeSeriesId = timeSeriesByEdisId.get(series.uuid());
        if (timeSeriesId == null) {
            LOG.debug("Skipping unmapped EDIS time series {}", series.uuid());
            return;
        }
        if (!CANONICAL_UNIT.equals(series.unit())) {
            LOG.warn("Skipping EDIS time series {}: unit must be cm", series.uuid());
            return;
        }
        EdisMessage.Sample sample = series.measurement();
        if (sample == null || sample.value() == null || !Double.isFinite(sample.value())) {
            LOG.warn("Skipping EDIS time series {}: missing or non-finite value", series.uuid());
            return;
        }
        Instant observedAt = parseTimestamp(sample.timestamp());
        if (observedAt == null) {
            LOG.warn("Skipping EDIS time series {}: timestamp must be ISO-8601 with an offset", series.uuid());
            return;
        }

        core.sendMeasurements(List.of(new Measurement(timeSeriesId, observedAt, sample.value())));
        LOG.debug("Forwarded EDIS time series {} at {}", series.uuid(), observedAt);
    }

    private static Instant parseTimestamp(String timestamp) {
        if (timestamp == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(timestamp).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
