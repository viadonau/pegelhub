package at.pegelhub.connector.mqtt;

import at.pegelhub.lib.PegelHubClient;
import at.pegelhub.lib.model.Measurement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

class MqttToCoreJobTest {
    private static final UUID LEVEL = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_LEVEL = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private final PegelHubClient core = mock(PegelHubClient.class);
    private final MqttToCoreJob job = new MqttToCoreJob(core);
    /** Every write the job attempted, as it was sent. */
    private final List<List<Measurement>> writes = new ArrayList<>();
    private final Set<UUID> refusedTimeSeries = new HashSet<>();

    @BeforeEach
    void recordWrites() {
        doAnswer(call -> {
            List<Measurement> batch = List.copyOf(call.getArgument(0));
            writes.add(batch);
            if (refusedTimeSeries.contains(batch.getFirst().getTimeSeriesId())) {
                throw new IllegalStateException("Core measurement write failed with status: 403");
            }
            return null;
        }).when(core).sendMeasurements(anyList());
    }

    @Test
    void sendsOneBatchPerTimeSeries() {
        Measurement first = reading(LEVEL, 150);
        Measurement other = reading(OTHER_LEVEL, 80);
        Measurement second = reading(LEVEL, 151);
        job.add(first);
        job.add(other);
        job.add(second);

        job.run();

        assertThat(writes).containsExactly(List.of(first, second), List.of(other));
    }

    @Test
    void retriesAFailedBatchTogetherWithLaterMeasurements() {
        refusedTimeSeries.add(LEVEL);
        Measurement first = reading(LEVEL, 150);
        job.add(first);
        job.run();

        refusedTimeSeries.clear();
        Measurement second = reading(LEVEL, 151);
        job.add(second);
        job.run();
        job.run();

        assertThat(writes).containsExactly(List.of(first), List.of(first, second));
    }

    @Test
    void aRefusedTimeSeriesDoesNotHoldBackOthers() {
        refusedTimeSeries.add(LEVEL);
        Measurement refused = reading(LEVEL, 150);
        Measurement other = reading(OTHER_LEVEL, 80);
        job.add(refused);
        job.add(other);

        job.run();
        job.run();

        assertThat(writes).containsExactly(List.of(refused), List.of(other), List.of(refused));
    }

    @Test
    void closeSendsWhatIsStillQueued() {
        Measurement queued = reading(LEVEL, 150);
        job.add(queued);

        job.close();

        assertThat(writes).containsExactly(List.of(queued));
    }

    private static Measurement reading(UUID timeSeriesId, double value) {
        return new Measurement(timeSeriesId, Instant.parse("2026-05-22T06:30:00Z"), value);
    }
}
