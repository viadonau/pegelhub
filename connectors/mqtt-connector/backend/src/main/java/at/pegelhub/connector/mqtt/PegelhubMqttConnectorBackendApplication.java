package at.pegelhub.connector.mqtt;

import at.pegelhub.connector.mqtt.config.MqttOutboundProperties;
import at.pegelhub.connector.mqtt.config.MqttProperties;
import at.pegelhub.connector.mqtt.config.MqttTopicsProperties;
import at.pegelhub.connector.mqtt.config.PegelhubCoreProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/** Main entry point for the Pegelhub MQTT Connector backend. */
@SpringBootApplication
@EnableConfigurationProperties({
  MqttProperties.class,
  MqttTopicsProperties.class,
  PegelhubCoreProperties.class,
  MqttOutboundProperties.class
})
public class PegelhubMqttConnectorBackendApplication {

  public static void main(String[] args) {
    SpringApplication.run(PegelhubMqttConnectorBackendApplication.class, args);
  }
}
