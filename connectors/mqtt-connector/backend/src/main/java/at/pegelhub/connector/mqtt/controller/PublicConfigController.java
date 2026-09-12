package at.pegelhub.connector.mqtt.controller;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PublicConfigController {
    private final Map<String, String> keycloak;

    public PublicConfigController(
            @Value("${connector.security.keycloak-url}") String url,
            @Value("${connector.security.realm}") String realm,
            @Value("${connector.security.browser-client-id}") String clientId) {
        keycloak = Map.of("url", url, "realm", realm, "clientId", clientId);
    }

    @GetMapping("/api/auth/config")
    public Map<String, String> config() {
        return keycloak;
    }
}
