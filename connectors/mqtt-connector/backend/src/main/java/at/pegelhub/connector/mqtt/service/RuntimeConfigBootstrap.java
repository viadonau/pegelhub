package at.pegelhub.connector.mqtt.service;

import at.pegelhub.connector.mqtt.config.MqttOutboundProperties;
import at.pegelhub.connector.mqtt.config.MqttProperties;
import at.pegelhub.connector.mqtt.config.MqttTopicsProperties;
import at.pegelhub.connector.mqtt.config.PegelhubCoreProperties;
import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import org.springframework.stereotype.Component;

/** Seeds the runtime configuration holder from the YAML-bound properties at startup. */
@Component
public class RuntimeConfigBootstrap {

  /**
   * Copies the Spring-bound configuration properties into the runtime holder.
   *
   * @param mqtt inbound MQTT properties bound from YAML
   * @param outbound outbound MQTT properties bound from YAML
   * @param core Pegelhub Core properties bound from YAML
   * @param runtime the runtime configuration holder to seed
   */
  public RuntimeConfigBootstrap(
      MqttProperties mqtt,
      MqttTopicsProperties topics,
      MqttOutboundProperties outbound,
      PegelhubCoreProperties core,
      RuntimeConfig runtime) {
    runtime.setMqtt(mqtt);
    runtime.setTopics(topics);
    runtime.setOutbound(outbound);
    runtime.setCore(core);
  }
}
