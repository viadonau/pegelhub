package at.pegelhub.connector.mqtt.service;

import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import at.pegelhub.connector.mqtt.mqtt.AbstractMqttConnection;
import at.pegelhub.connector.mqtt.mqtt.MqttConnection;
import at.pegelhub.connector.mqtt.mqtt.MqttOutboundConnection;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Service;

/** Keeps configuration available during broker outages and owns connection retries and shutdown. */
@Slf4j
@Service
@RequiredArgsConstructor
public class MqttConnectorService implements CommandLineRunner {
  private final RuntimeConfig runtime;
  private final MqttConnection inbound;
  private final MqttOutboundConnection outbound;
  private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
  private ScheduledFuture<?> inboundTask;
  private ScheduledFuture<?> outboundTask;

  @Override
  public void run(String... args) {
    start();
  }

  public synchronized void start() {
    if (!runtime.mqtt().autoStart() || inboundTask != null) return;
    if (runtime.outbound().enabled()) {
      outboundTask = schedule(outbound, runtime.outbound().delayInterval());
    }
    inboundTask = schedule(inbound, runtime.mqtt().delayInterval());
  }

  private ScheduledFuture<?> schedule(AbstractMqttConnection connection, int delay) {
    return scheduler.scheduleWithFixedDelay(() -> {
      try {
        connection.connect();
      } catch (Exception exception) {
        log.warn("MQTT connection unavailable; retrying in {} seconds", delay);
      }
    }, 0, delay, TimeUnit.SECONDS);
  }

  public synchronized void restart() {
    teardown();
    start();
  }

  private void teardown() {
    if (inboundTask != null) inboundTask.cancel(false);
    if (outboundTask != null) outboundTask.cancel(false);
    inboundTask = null;
    outboundTask = null;
    inbound.disconnect();
    outbound.disconnect();
  }

  @PreDestroy
  public synchronized void stop() {
    teardown();
    scheduler.shutdown();
    try {
      if (!scheduler.awaitTermination(15, TimeUnit.SECONDS)) scheduler.shutdownNow();
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      scheduler.shutdownNow();
    }
  }
}
