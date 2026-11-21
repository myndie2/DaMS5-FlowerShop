package fr.flowershop.productservice.integration.configuration;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "flowershop.monitoring.enabled=true",
        "flowershop.monitoring.username=monitoring-test",
        "flowershop.monitoring.password=monitoring-test-password"
})
@AutoConfigureMockMvc
@Tag("integration")
class MonitoringSecurityIntegrationTest extends PostgresTestSupport {

    @Autowired
    private MockMvc mockMvc;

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
    void monitoringCredentialsDoNotAllowReadingPrices() throws Exception {
        mockMvc.perform(get(
                        "/variants/11111111-1111-4111-8111-111111111111/price"
                ).with(httpBasic(
                        "monitoring-test",
                        "monitoring-test-password"
                )))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void monitoringCredentialsDoNotAllowCatalogWrites() throws Exception {
        mockMvc.perform(post("/products")
                        .with(httpBasic(
                                "monitoring-test",
                                "monitoring-test-password"
                        )))
                .andExpect(status().isUnauthorized());
    }
}