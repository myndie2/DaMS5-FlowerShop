package fr.flowershop.kpiservice.integration.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.ActiveProfiles;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import fr.flowershop.kpiservice.support.PostgresTestSupport;

@ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "flowershop.monitoring.enabled=true",
        "flowershop.monitoring.username=monitoring-test",
        "flowershop.monitoring.password=monitoring-test-password"
})
@AutoConfigureMockMvc
class MonitoringSecurityIntegrationTest extends PostgresTestSupport {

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