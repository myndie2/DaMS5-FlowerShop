package fr.flowershop.userservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import fr.flowershop.userservice.config.SecurityConfig;
import fr.flowershop.userservice.controllers.UserController;
import fr.flowershop.userservice.controllers.AdminController;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({UserController.class, AdminController.class})
@Import(SecurityConfig.class)
@AutoConfigureMockMvc
class SecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void givenNoToken_whenAccessProtected_thenUnauthorized() throws Exception {
        mockMvc.perform(get("/user/profile"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void givenUserRole_whenAccessUserProfile_thenOk() throws Exception {
        mockMvc.perform(get("/user/profile")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk());
    }

    @Test
    void givenUserRole_whenAccessAdminDashboard_thenForbidden() throws Exception {
        mockMvc.perform(get("/admin/dashboard")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void givenAdminRole_whenAccessAdminDashboard_thenOk() throws Exception {
        mockMvc.perform(get("/admin/dashboard")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }
}
