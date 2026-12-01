package at.pegelhub.connector.mqtt.edis;

import at.pegelhub.lib.PegelHubClient;
import at.pegelhub.lib.model.Measurement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class EdisMessageProcessorTest {
    private static final UUID SERIES = UUID.fromString("00000000-0000-0000-0000-000000000123");
    private static final String PAYLOAD = """
            {"uuid":"station-uuid","number":"1","water":{"shortname":"Donau"},
             "timeseries":{"uuid":"edis-series","longname":"Wasserstand","shortname":"W","unit":"cm",
             "equidistance":15,"measurement":{"timestamp":"2026-05-22T08:30:00+02:00","value":153.0}}}
            """;

    private final PegelHubClient core = mock(PegelHubClient.class);
    private final EdisMessageProcessor processor = new EdisMessageProcessor(Map.of("edis-series", SERIES), core);

    @Test
    void writesMappedWaterLevelAsUtcInstant() {
        processor.process(bytes(PAYLOAD));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Measurement>> written = ArgumentCaptor.forClass(List.class);
        verify(core).sendMeasurements(written.capture());
        Measurement measurement = written.getValue().getFirst();
        assertThat(measurement.getTimeSeriesId()).isEqualTo(SERIES);
        assertThat(measurement.getObservedAt()).isEqualTo(Instant.parse("2026-05-22T06:30:00Z"));
        assertThat(measurement.getValue()).isEqualTo(153.0);
    }

    @ParameterizedTest
    @MethodSource("unwritablePayloads")
    void skipsPayloadsThatCanNeverBeWritten(String payload) {
        processor.process(bytes(payload));

        verify(core, never()).sendMeasurements(anyList());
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
                PAYLOAD.replace("\"uuid\":\"edis-series\",", ""),
                PAYLOAD.replace("edis-series", "unmapped-series"),
                // Not a reading in cm with an explicit offset
                PAYLOAD.replace("\"unit\":\"cm\"", "\"unit\":\"m\""),
                PAYLOAD.replace("\"unit\":\"cm\",", ""),
                PAYLOAD.replace("153.0", "null"),
                PAYLOAD.replace("153.0", "\"NaN\""),
                PAYLOAD.replace("2026-05-22T08:30:00+02:00", "2026-05-22T08:30:00"),
                PAYLOAD.replace("\"timestamp\":\"2026-05-22T08:30:00+02:00\",", ""));
    }

    @Test
    void throwsCoreFailuresSoTheMessageIsNotAcknowledged() {
        doThrow(new IllegalStateException("Core unavailable")).when(core).sendMeasurements(anyList());

        assertThatThrownBy(() -> processor.process(bytes(PAYLOAD))).hasMessage("Core unavailable");
    }

    private static byte[] bytes(String payload) {
        return payload.getBytes(StandardCharsets.UTF_8);
    }
}
