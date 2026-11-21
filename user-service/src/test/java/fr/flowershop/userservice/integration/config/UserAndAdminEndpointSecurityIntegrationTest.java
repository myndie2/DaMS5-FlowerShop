package fr.flowershop.userservice.integration.config;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import fr.flowershop.userservice.config.SecurityConfig;
import fr.flowershop.userservice.controllers.AdminController;
import fr.flowershop.userservice.controllers.UserController;
import fr.flowershop.userservice.services.UserService;

@WebMvcTest({UserController.class, AdminController.class})
@Import(SecurityConfig.class)
@AutoConfigureMockMvc
@Tag("integration")
class UserAndAdminEndpointSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    // On "simule" le UserService pour que le contrôleur puisse démarrer sans erreur
    @MockitoBean
    private UserService userService;

    @Test
    void givenNoToken_whenAccessProtected_thenUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/users/profile"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void givenUserRole_whenAccessUserProfile_thenOk() throws Exception {
        mockMvc.perform(get("/api/v1/users/profile")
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