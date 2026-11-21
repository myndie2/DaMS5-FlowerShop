package fr.flowershop.orderservice.integration.config;

import org.junit.jupiter.api.Tag;
import fr.flowershop.orderservice.config.SecurityConfig;
import fr.flowershop.orderservice.config.MonitoringSecurityConfig;
import fr.flowershop.orderservice.config.CheckoutProperties;
import org.junit.jupiter.api.Test;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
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
                "spring.cloud.config.enabled=false",
                "spring.cloud.bus.enabled=false",
                "flowershop.monitoring.enabled=true",
                "flowershop.orders.metrics-enabled=true",
                "flowershop.monitoring.username=monitoring-test",
                "flowershop.monitoring.password=monitoring-test-password",
                "flowershop.orders.creation-enabled=false",
                "flowershop.orders.consultation-enabled=true",
                "flowershop.orders.payments-enabled=false"
        }
)
@EnableConfigurationProperties(CheckoutProperties.class)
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

    @MockitoBean
    private MeterRegistry meterRegistry;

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
    void monitoringCredentialsDoNotAllowReadingOrders() throws Exception {
        mockMvc.perform(get("/orders")
                        .with(httpBasic(
                                "monitoring-test",
                                "monitoring-test-password"
                        )))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void monitoringCredentialsDoNotAllowAdministrativeReads() throws Exception {
        mockMvc.perform(get("/admin/orders")
                        .with(httpBasic(
                                "monitoring-test",
                                "monitoring-test-password"
                        )))
                .andExpect(status().isUnauthorized());
    }

    @RestController
    public static class TestController {

        // Cibles fictives : les véritables règles de sécurité sont utilisées.
        @GetMapping({
                "/actuator/prometheus",
                "/orders",
                "/admin/orders"
        })
        String response() {
            return "ok";
        }
    }
}