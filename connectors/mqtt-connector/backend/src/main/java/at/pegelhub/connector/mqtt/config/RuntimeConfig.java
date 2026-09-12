package at.pegelhub.connector.mqtt.config;

import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/** Holds the current configuration, swappable at runtime via the config API. */
@Component
public class RuntimeConfig {

  private final AtomicReference<MqttProperties> mqtt = new AtomicReference<>();
  private final AtomicReference<MqttOutboundProperties> outbound = new AtomicReference<>();
  private final AtomicReference<PegelhubCoreProperties> core = new AtomicReference<>();
  private final AtomicReference<MqttTopicsProperties> topics = new AtomicReference<>();

  /**
   * Returns the current inbound MQTT configuration.
   *
   * @return the inbound MQTT configuration
   */
  public MqttProperties mqtt() {
    return mqtt.get();
  }

  /**
   * Returns the current outbound MQTT configuration.
   *
   * @return the outbound MQTT configuration
   */
  public MqttOutboundProperties outbound() {
    return outbound.get();
  }

  /**
   * Returns the current Pegelhub Core configuration.
   *
   * @return the Pegelhub Core configuration
   */
  public PegelhubCoreProperties core() {
    return core.get();
  }

  /**
   * Returns the current MQTT topics configuration.
   *
   * @return the MQTT topics configuration
   */
  public MqttTopicsProperties topics() {
    return topics.get();
  }

  /**
   * Replaces the MQTT topics configuration.
   *
   * @param value the new MQTT topics configuration
   */
  public void setTopics(MqttTopicsProperties value) {
    topics.set(value);
  }

  /**
   * Replaces the inbound MQTT configuration.
   *
   * @param value the new inbound MQTT configuration
   */
  public void setMqtt(MqttProperties value) {
    requireDistinctClients(value, outbound.get());
    var previous = mqtt.get();
    if (previous != null && blank(value.password()) && previous.broker().equals(value.broker())
        && previous.clientId().equals(value.clientId())
        && previous.useTls() == value.useTls()
        && java.util.Objects.equals(previous.username(), value.username())) {
      value = new MqttProperties(value.broker(), value.clientId(), value.qos(), value.useTls(),
          value.username(), previous.password(), value.delayInterval(), value.autoStart());
    }
    mqtt.set(value);
  }

  /**
   * Replaces the outbound MQTT configuration.
   *
   * @param value the new outbound MQTT configuration
   */
  public void setOutbound(MqttOutboundProperties value) {
    requireDistinctClients(mqtt.get(), value);
    var previous = outbound.get();
    if (previous != null && blank(value.password()) && previous.broker().equals(value.broker())
        && previous.clientId().equals(value.clientId())
        && previous.useTls() == value.useTls()
        && java.util.Objects.equals(previous.username(), value.username())) {
      value = new MqttOutboundProperties(value.enabled(), value.broker(), value.clientId(),
          value.qos(), value.useTls(), value.username(), previous.password(), value.delayInterval());
    }
    outbound.set(value);
  }

  /**
   * Replaces the Pegelhub Core configuration.
   *
   * @param value the new Pegelhub Core configuration
   */
  public void setCore(PegelhubCoreProperties value) {
    var previous = core.get();
    var auth = value.authentication();
    if (blank(auth.clientSecret()) && previous != null && previous.baseUrl().equals(value.baseUrl())
        && previous.authentication().tokenUrl().equals(auth.tokenUrl())
        && previous.authentication().clientId().equals(auth.clientId())) {
      value = new PegelhubCoreProperties(value.baseUrl(), new PegelhubCoreProperties.Authentication(
          auth.tokenUrl(), auth.clientId(), previous.authentication().clientSecret()), value.timeSeriesMappings());
    }
    at.pegelhub.lib.config.ConfigValidation.requireText(
        value.authentication().clientSecret(), "authentication.clientSecret");
    core.set(value);
  }

  private static boolean blank(String value) {
    return value == null || value.isEmpty();
  }

  private static void requireDistinctClients(MqttProperties inbound, MqttOutboundProperties outbound) {
    if (inbound != null && outbound != null && outbound.enabled()
        && inbound.broker().host().equalsIgnoreCase(outbound.broker().host())
        && inbound.broker().port() == outbound.broker().port()
        && inbound.clientId().equals(outbound.clientId())) {
      throw new IllegalArgumentException("Inbound and outbound MQTT client IDs must be distinct");
    }
  }
}
