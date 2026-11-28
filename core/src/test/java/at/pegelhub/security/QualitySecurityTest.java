package at.pegelhub.security;

import at.pegelhub.modules.quality.api.QualityController;
import at.pegelhub.modules.quality.application.QualityProperties;
import at.pegelhub.modules.quality.application.QualityService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(QualityController.class)
@ImportAutoConfiguration({
        SecurityAutoConfiguration.class,
        ServletWebSecurityAutoConfiguration.class,
        SecurityFilterAutoConfiguration.class
})
@Import({SecurityConfiguration.class, JwtAuthorityMapper.class})
@TestPropertySource(properties = "pegelhub.security.issuer-uri=http://issuer.test/realms/pegelhub")
class QualitySecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private QualityService quality;

    @MockitoBean
    private QualityProperties properties;

    @ParameterizedTest
    @CsvSource({
            "USER,   system:admin,                    profiles,           200",
            "USER,   metadata:write,                  profiles,           403",
            "CLIENT, system:admin,                    profiles,           403",
            "USER,   system:admin,                    runs,               200",
            "USER,   metadata:read measurement:read,  runs,               200",
            "USER,   metadata:read,                   runs,               403",
            "CLIENT, metadata:read measurement:read,  runs,               403",
            "USER,   metadata:read measurement:read,  conditions,         200",
            "USER,   metadata:read measurement:read,  conditions/history, 200",
            "USER,   metadata:read,                   conditions,         403"})
    void administratorsConfigureAndMonitoringUsersRead(
            String actorType, String roles, String path, int expectedStatus) throws Exception {
        signedIn(actorType, roles);

        mockMvc.perform(get("/api/v1/quality/" + path).header("Authorization", "Bearer test"))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    void pagesAreBounded() throws Exception {
        signedIn("USER", "system:admin");

        mockMvc.perform(get("/api/v1/quality/runs?limit=201").header("Authorization", "Bearer test"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/quality/runs?offset=-1").header("Authorization", "Bearer test"))
                .andExpect(status().isBadRequest());
    }

    private void signedIn(String actorType, String roles) {
        when(jwtDecoder.decode("test")).thenReturn(Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject("test")
                .claim(CurrentActor.ACTOR_TYPE_CLAIM, actorType)
                .claim("resource_access", Map.of(PegelHubSecurityProperties.API_AUDIENCE,
                        Map.of("roles", List.of(roles.split(" ")))))
                .build());
    }
}
