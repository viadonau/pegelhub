package at.pegelhub.connector.mqtt.edis;

import at.pegelhub.lib.model.Measurement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class EdisMessageParserTest {
    private static final UUID SERIES = UUID.fromString("00000000-0000-0000-0000-000000000123");
    /** The {@code timeseries.uuid} of the EDIS series that is mapped to {@link #SERIES}. */
    private static final String EDIS_SERIES = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
    private static final String PAYLOAD = """
            {"uuid":"station-uuid","number":"1","water":{"shortname":"Donau"},
             "timeseries":{"uuid":"%s","longname":"Wasserstand","shortname":"W","unit":"cm",
             "equidistance":15,"measurement":{"timestamp":"2026-05-22T08:30:00+02:00","value":153.0}}}
            """.formatted(EDIS_SERIES);

    private final EdisMessageParser parser = new EdisMessageParser(Map.of(UUID.fromString(EDIS_SERIES), SERIES));

    @Test
    void readsMappedWaterLevelAsUtcInstant() {
        Measurement measurement = parser.parse(bytes(PAYLOAD)).orElseThrow();

        assertThat(measurement.getTimeSeriesId()).isEqualTo(SERIES);
        assertThat(measurement.getObservedAt()).isEqualTo(Instant.parse("2026-05-22T06:30:00Z"));
        assertThat(measurement.getValue()).isEqualTo(153.0);
    }

    @Test
    void matchesTheEdisIdInAnyCase() {
        String upperCase = PAYLOAD.replace(EDIS_SERIES, EDIS_SERIES.toUpperCase());

        assertThat(parser.parse(bytes(upperCase))).map(Measurement::getTimeSeriesId).contains(SERIES);
    }

    @ParameterizedTest
    @MethodSource("unwritablePayloads")
    void skipsPayloadsThatCanNeverBeWritten(String payload) {
        assertThat(parser.parse(bytes(payload))).isEmpty();
    }

    private static Stream<String> unwritablePayloads() {
        return Stream.of(
                // Not one JSON object with a time series
                "",
                "not json",
                "{bad json}",
                "[]",
                "null",
                "{}",
                PAYLOAD + "garbage",
                PAYLOAD + PAYLOAD,
                // Not a mapped water level
                PAYLOAD.replace("Wasserstand", "Abfluss"),
                PAYLOAD.replace("\"uuid\":\"" + EDIS_SERIES + "\",", ""),
                PAYLOAD.replace(EDIS_SERIES, "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"),
                // Mappings use UUIDs, so an id that is not one is never mapped
                PAYLOAD.replace(EDIS_SERIES, "edis-series"),
                // Not a reading in cm with an explicit offset
                PAYLOAD.replace("\"unit\":\"cm\"", "\"unit\":\"m\""),
                PAYLOAD.replace("\"unit\":\"cm\",", ""),
                PAYLOAD.replace("153.0", "null"),
                PAYLOAD.replace("153.0", "\"NaN\""),
                PAYLOAD.replace("2026-05-22T08:30:00+02:00", "2026-05-22T08:30:00"),
                PAYLOAD.replace("\"timestamp\":\"2026-05-22T08:30:00+02:00\",", ""));
    }

    private static byte[] bytes(String payload) {
        return payload.getBytes(StandardCharsets.UTF_8);
    }
}
