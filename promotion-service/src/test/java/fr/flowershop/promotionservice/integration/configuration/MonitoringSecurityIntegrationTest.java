package fr.flowershop.promotionservice.integration.configuration;

import org.junit.jupiter.api.Tag;
import fr.flowershop.promotionservice.configuration.MonitoringSecurityConfig;
import fr.flowershop.promotionservice.configuration.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = MonitoringSecurityIntegrationTest.TestController.class,
        properties = {
                "flowershop.monitoring.enabled=true",
                "flowershop.monitoring.username=monitoring-test",
                "flowershop.monitoring.password=monitoring-test-password"
        }
)
@Import({
        SecurityConfig.class,
        MonitoringSecurityConfig.class,
        MonitoringSecurityIntegrationTest.TestController.class
})
@Tag("integration")
class MonitoringSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void rejectsMetricsWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void allowsMetricsWithMonitoringCredentials() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")
                        .with(httpBasic(
                                "monitoring-test",
                                "monitoring-test-password"
                        )))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsMetricsWithInvalidPassword() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")
                        .with(httpBasic(
                                "monitoring-test",
                                "incorrect-password"
                        )))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void monitoringCredentialsDoNotAllowBusinessReads() throws Exception {
        mockMvc.perform(get("/promotions")
                        .with(httpBasic(
                                "monitoring-test",
                                "monitoring-test-password"
                        )))
                .andExpect(status().isUnauthorized());
    }

    @RestController
    public static class TestController {

        // Cibles fictives : ce test vérifie les chaînes de sécurité.
        @GetMapping({"/actuator/prometheus", "/promotions"})
        String response() {
            return "ok";
        }
    }
}