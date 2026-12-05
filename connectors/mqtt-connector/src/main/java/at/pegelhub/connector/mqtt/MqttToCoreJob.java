package at.pegelhub.connector.mqtt;

import at.pegelhub.lib.PegelHubClient;
import at.pegelhub.lib.model.Measurement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Writes received measurements to Core, one batch per Core time series, like the IEC connector's
 * {@code IecToCoreJob}.
 *
 * <p>A batch that Core refuses stays pending and is sent again, with any newer measurements, on the next
 * run. Other time series are not held back. Pending measurements are kept only in memory: they are lost
 * if the connector stops before Core accepts them.
 */
public final class MqttToCoreJob implements Runnable {
    private static final Logger LOG = LoggerFactory.getLogger(MqttToCoreJob.class);

    // Filled by the MQTT callback thread; everything else runs only on this job's thread.
    private final BlockingQueue<Measurement> receivedMeasurements = new LinkedBlockingQueue<>();
    private final Map<UUID, List<Measurement>> pendingMeasurements = new LinkedHashMap<>();
    private final Set<UUID> failingTimeSeries = new HashSet<>();
    private final PegelHubClient coreClient;

    public MqttToCoreJob(PegelHubClient coreClient) {
        this.coreClient = coreClient;
    }

    /** Queues a measurement for the next run. */
    public void add(Measurement measurement) {
        receivedMeasurements.add(measurement);
    }

    @Override
    public void run() {
        addReceivedToPendingBatches();
        sendPendingBatches();
    }

    private void addReceivedToPendingBatches() {
        List<Measurement> received = new ArrayList<>();
        receivedMeasurements.drainTo(received);
        for (Measurement measurement : received) {
            pendingMeasurements.computeIfAbsent(measurement.getTimeSeriesId(), id -> new ArrayList<>()).add(measurement);
        }
    }

    private void sendPendingBatches() {
        Iterator<Map.Entry<UUID, List<Measurement>>> pending = pendingMeasurements.entrySet().iterator();
        while (pending.hasNext()) {
            Map.Entry<UUID, List<Measurement>> batch = pending.next();
            if (send(batch.getKey(), batch.getValue())) {
                pending.remove();
            }
        }
    }

    /** Returns whether Core accepted the batch. Only the first failure of a time series is a warning. */
    private boolean send(UUID timeSeriesId, List<Measurement> measurements) {
        try {
            coreClient.sendMeasurements(measurements);
        } catch (RuntimeException e) {
            if (failingTimeSeries.add(timeSeriesId)) {
                LOG.warn("Core write failed for time series {} ({}); keeping its measurements and retrying",
                        timeSeriesId, e.toString());
            } else {
                LOG.debug("Core write failed again for time series {} ({})", timeSeriesId, e.toString());
            }
            return false;
        }
        if (failingTimeSeries.remove(timeSeriesId)) {
            LOG.info("Core write for time series {} works again", timeSeriesId);
        }
        LOG.info("Sent {} measurement(s) for time series {}", measurements.size(), timeSeriesId);
        return true;
    }
}
