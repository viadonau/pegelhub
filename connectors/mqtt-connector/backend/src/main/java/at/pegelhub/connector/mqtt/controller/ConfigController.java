package at.pegelhub.connector.mqtt.controller;

import at.pegelhub.connector.mqtt.config.*;
import at.pegelhub.connector.mqtt.service.MqttConnectorService;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import java.io.IOException;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Operator-only runtime settings. Deployment YAML remains the source of truth after restart. */
@RestController
@RequestMapping("/api/config")
public class ConfigController {
  private final RuntimeConfig runtime;
  private final MqttConnectorService service;
  private final YAMLMapper yaml = YAMLMapper.builder()
      .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
      .propertyNamingStrategy(PropertyNamingStrategies.KEBAB_CASE).build();

  public ConfigController(RuntimeConfig runtime, MqttConnectorService service) {
    this.runtime = runtime;
    this.service = service;
  }

  @GetMapping("/mqtt-broker")
  public MqttProperties mqtt() {
    var config = runtime.mqtt();
    return new MqttProperties(config.broker(), config.clientId(), config.qos(), config.useTls(),
        config.username(), "", config.delayInterval(), config.autoStart());
  }

  @PutMapping("/mqtt-broker")
  public synchronized void mqtt(@RequestBody MqttProperties config) {
    runtime.setMqtt(config);
    service.restart();
  }

  @PostMapping(value = "/mqtt-broker/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public void mqtt(@RequestPart("file") MultipartFile file) throws IOException {
    mqtt(parse(file, MqttProperties.class, "mqtt"));
  }

  @GetMapping("/mqtt-topics")
  public MqttTopicsProperties topics() { return runtime.topics(); }

  @PutMapping("/mqtt-topics")
  public synchronized void topics(@RequestBody MqttTopicsProperties config) {
    runtime.setTopics(config);
    service.restart();
  }

  @PostMapping(value = "/mqtt-topics/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public void topics(@RequestPart("file") MultipartFile file) throws IOException {
    topics(parse(file, MqttTopicsProperties.class, "mqtt-topics"));
  }

  @GetMapping("/mqtt-outbound")
  public MqttOutboundProperties outbound() {
    var config = runtime.outbound();
    return new MqttOutboundProperties(config.enabled(), config.broker(), config.clientId(),
        config.qos(), config.useTls(), config.username(), "", config.delayInterval());
  }

  @PutMapping("/mqtt-outbound")
  public synchronized void outbound(@RequestBody MqttOutboundProperties config) {
    runtime.setOutbound(config);
    service.restart();
  }

  @PostMapping(value = "/mqtt-outbound/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public void outbound(@RequestPart("file") MultipartFile file) throws IOException {
    outbound(parse(file, MqttOutboundProperties.class, "mqtt", "outbound"));
  }

  @GetMapping("/pegelhub-core")
  public Map<String, Object> core() {
    var config = runtime.core();
    return Map.of("baseUrl", config.baseUrl(), "timeSeriesMappings", config.timeSeriesMappings(),
        "authentication", Map.of("tokenUrl", config.authentication().tokenUrl(),
            "clientId", config.authentication().clientId(), "clientSecret", ""));
  }

  @PutMapping("/pegelhub-core")
  public synchronized void core(@RequestBody PegelhubCoreProperties config) {
    runtime.setCore(config);
  }

  @PostMapping(value = "/pegelhub-core/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public void core(@RequestPart("file") MultipartFile file) throws IOException {
    core(parse(file, PegelhubCoreProperties.class, "pegelhub", "core"));
  }

  private <T> T parse(MultipartFile file, Class<T> type, String... prefix) throws IOException {
    try (var input = file.getInputStream()) {
      var node = yaml.readTree(input);
      if (node == null || !node.isObject()) throw new IllegalArgumentException("YAML object required");
      if (node.has(prefix[0])) {
        for (String segment : prefix) node = node.path(segment);
      }
      T config = yaml.treeToValue(node, type);
      if (config == null) throw new IllegalArgumentException("Configuration must not be null");
      return config;
    }
  }
}
