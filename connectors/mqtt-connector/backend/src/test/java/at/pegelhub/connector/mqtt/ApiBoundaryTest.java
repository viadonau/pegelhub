package at.pegelhub.connector.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import at.pegelhub.connector.mqtt.config.RuntimeConfig;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "mqtt.auto-start=false")
@AutoConfigureMockMvc
class ApiBoundaryTest {
  @Autowired MockMvc http;
  @Autowired RuntimeConfig runtime;
  @MockitoBean JwtDecoder decoder;

  @Test
  void configRequiresAnOperatorAdminAndNeverReturnsCredentials() throws Exception {
    for (String endpoint : List.of("mqtt-broker", "mqtt-outbound", "mqtt-topics", "pegelhub-core")) {
      http.perform(get("/api/config/" + endpoint)).andExpect(status().isUnauthorized());
      when(decoder.decode("client")).thenReturn(token("CLIENT", "pegelhub-core-api", "system:admin"));
      http.perform(get("/api/config/" + endpoint).header("Authorization", "Bearer client"))
          .andExpect(status().isForbidden());
      when(decoder.decode("reader")).thenReturn(token("USER", "pegelhub-core-api", "measurement:read"));
      http.perform(get("/api/config/" + endpoint).header("Authorization", "Bearer reader"))
          .andExpect(status().isForbidden());
      when(decoder.decode("foreign")).thenReturn(token("USER", "other-api", "system:admin"));
      http.perform(get("/api/config/" + endpoint).header("Authorization", "Bearer foreign"))
          .andExpect(status().isForbidden());
      admin();
      http.perform(get("/api/config/" + endpoint).header("Authorization", "Bearer admin"))
          .andExpect(status().isOk()).andExpect(content().string(not(containsString("change-me"))));
    }
    http.perform(get("/api/auth/config")).andExpect(status().isOk())
        .andExpect(jsonPath("$.clientId").value("pegelhub-mqtt-frontend"));
    http.perform(get("/actuator/health")).andExpect(status().isOk());
  }

  @Test
  void invalidJsonAndYamlLeaveTheActiveSettingsUntouched() throws Exception {
    admin();
    var previous = runtime.outbound();
    for (String body : List.of("{}", "null", """
        {"enabled":true,"broker":null,"clientId":"out","qos":9,"delayInterval":0}
        """)) {
      http.perform(put("/api/config/mqtt-outbound").header("Authorization", "Bearer admin")
          .contentType("application/json").content(body)).andExpect(status().isBadRequest());
      assertThat(runtime.outbound()).isSameAs(previous);
    }
    var topics = runtime.topics();
    for (String yaml : List.of("mqtt-topics:\n  topics: []", "topics: ['bad/#/filter']",
        "topics: ['first']\ntopics: ['second']", "null")) {
      http.perform(multipart("/api/config/mqtt-topics/upload").file(file(yaml))
          .header("Authorization", "Bearer admin")).andExpect(status().isBadRequest());
      assertThat(runtime.topics()).isSameAs(topics);
    }
  }

  @Test
  void wrappedDeploymentYamlWorksAndBlankSecretsPreserveTheCurrentCredential() throws Exception {
    admin();
    var previous = runtime.core();
    String yaml = """
        pegelhub:
          core:
            base-url: %s
            authentication:
              token-url: %s
              client-id: %s
              client-secret: ""
            time-series-mappings:
              other-series: 00000000-0000-0000-0000-000000000456
        """.formatted(previous.baseUrl(), previous.authentication().tokenUrl(), previous.authentication().clientId());
    try {
      http.perform(multipart("/api/config/pegelhub-core/upload").file(file(yaml))
          .header("Authorization", "Bearer admin")).andExpect(status().isOk());
      assertThat(runtime.core().authentication().clientSecret()).isEqualTo(previous.authentication().clientSecret());
      assertThat(runtime.core().timeSeriesMappings()).containsKey("other-series");
      http.perform(get("/api/config/pegelhub-core").header("Authorization", "Bearer admin"))
          .andExpect(jsonPath("$.authentication.clientSecret").value(""));
      http.perform(multipart("/api/config/pegelhub-core/upload")
          .file(file(yaml.replace(previous.authentication().tokenUrl(), "http://other.example/token")))
          .header("Authorization", "Bearer admin")).andExpect(status().isBadRequest());
      assertThat(runtime.core().authentication().tokenUrl()).isEqualTo(previous.authentication().tokenUrl());
    } finally {
      runtime.setCore(previous);
    }
  }

  private void admin() {
    when(decoder.decode("admin")).thenReturn(token("USER", "pegelhub-core-api", "system:admin"));
  }

  private static Jwt token(String actor, String audience, String role) {
    return Jwt.withTokenValue("test").header("alg", "RS256").subject("operator")
        .claim("pegelhub_actor_type", actor)
        .claim("resource_access", Map.of(audience, Map.of("roles", List.of(role)))).build();
  }

  private static MockMultipartFile file(String yaml) {
    return new MockMultipartFile("file", "config.yml", "application/yaml", yaml.getBytes(StandardCharsets.UTF_8));
  }
}
