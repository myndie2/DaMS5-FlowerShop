package fr.flowershop.kpiservice.integration.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "flowershop.monitoring.enabled=true",
        "flowershop.monitoring.username=monitoring-test",
        "flowershop.monitoring.password=monitoring-test-password"
})
@AutoConfigureMockMvc
@Testcontainers
class MonitoringSecurityIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.6");

    @Autowired
    private MockMvc mockMvc;

    @Test
    void rejectsMetricsWithoutCredentials() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void allowsMetricsWithMonitoringCredentials() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")
                        .with(httpBasic("monitoring-test", "monitoring-test-password")))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsMetricsWithAnInvalidPassword() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")
                        .with(httpBasic("monitoring-test", "incorrect-password")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void monitoringCredentialsDoNotGrantAccessToAdminKpis() throws Exception {
        mockMvc.perform(get("/admin/orders/daily")
                        .param("from", "2026-11-27")
                        .param("to", "2026-11-27")
                        .with(httpBasic("monitoring-test", "monitoring-test-password")))
                .andExpect(status().isUnauthorized());
    }
}