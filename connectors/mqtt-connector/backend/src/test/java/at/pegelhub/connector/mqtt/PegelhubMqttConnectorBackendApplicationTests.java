package at.pegelhub.connector.mqtt;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(
    properties = {
      "mqtt.auto-start=false",
      "mqtt.broker.host=localhost",
      "mqtt.broker.port=1883",
      "mqtt.client-id=test-client",
      "mqtt.qos=1",
      "mqtt.use-tls=false",
      "mqtt.delay-interval=5",
      "mqtt.topics[0]=test/topic"
    })
class PegelhubMqttConnectorBackendApplicationTests {
  @Test
  void contextLoads() {}
}
