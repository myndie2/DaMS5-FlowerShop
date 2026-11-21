package fr.flowershop.logservice.integration.config;

import org.junit.jupiter.api.Tag;
import fr.flowershop.logservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
@AutoConfigureMockMvc
@Tag("integration")
class LogSecurityIntegrationTest extends PostgresTestSupport {

    @Autowired
    MockMvc mockMvc;

    @Test
    void rejectsAnonymousLogConsultation() throws Exception {
        mockMvc.perform(get("/logs"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER")
    void rejectsUserLogConsultation() throws Exception {
        mockMvc.perform(get("/logs"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void allowsAdminLogConsultation() throws Exception {
        mockMvc.perform(get("/logs"))
                .andExpect(status().isOk());
    }

    @Test
    void allowsAnonymousLivenessProbe() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsAnonymousMetricsAccess() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER")
    void rejectsUserMetricsAccess() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void rejectsUndeclaredLogWrite() throws Exception {
        mockMvc.perform(post("/logs")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void rejectsUndeclaredPath() throws Exception {
        mockMvc.perform(get("/undeclared"))
                .andExpect(status().isForbidden());
    }
}