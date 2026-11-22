package fr.flowershop.userservice.integration.controllers;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import fr.flowershop.userservice.config.SecurityConfig;
import fr.flowershop.userservice.controllers.UserController;
import fr.flowershop.userservice.services.UserService;

/**
 * Teste la sécurité réelle de {@link SecurityConfig} (filtre JWT, convertisseur
 * des rôles Keycloak "realm_access", @PreAuthorize) sur {@link UserController}.
 *
 * Seule la couche web est chargée : pas de base de données, Flyway, Kafka ni
 * Config Server. Le JwtDecoder est simulé : on lui fait renvoyer un Jwt
 * construit à la main, ce qui permet de passer par le vrai
 * JwtAuthenticationConverter de SecurityConfig.
 */
@WebMvcTest(UserController.class)
@Import(SecurityConfig.class)
class UserControllerSecurityTest {

    private static final String PROFILE_URL = "/api/v1/users/profile";
    private static final String TOKEN = "test-token";
    private static final String SUBJECT = "109433d2-6392-4e8f-aff2-d2f68a68d161";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private UserService userService;

    /** Simule un token Keycloak valide portant les rôles du realm donnés. */
    private void givenValidTokenWithRoles(String... roles) {
        Jwt jwt = Jwt.withTokenValue(TOKEN)
                .header("alg", "none")
                .subject(SUBJECT)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("realm_access", Map.of("roles", List.of(roles)))
                .build();
        given(jwtDecoder.decode(TOKEN)).willReturn(jwt);
    }

    private static String bearer() {
        return "Bearer " + TOKEN;
    }

    // 401 : aucune authentification
    @Test
    void whenGetProfileWithoutToken_thenReturns401() throws Exception {
        mockMvc.perform(get(PROFILE_URL))
               .andExpect(status().isUnauthorized());

        verifyNoInteractions(userService);
    }

    // 401 : token présent mais rejeté par le décodeur (signature, expiration...)
    @Test
    void whenGetProfileWithInvalidToken_thenReturns401() throws Exception {
        given(jwtDecoder.decode(TOKEN)).willThrow(new BadJwtException("invalid"));

        mockMvc.perform(get(PROFILE_URL).header(HttpHeaders.AUTHORIZATION, bearer()))
               .andExpect(status().isUnauthorized());

        verifyNoInteractions(userService);
    }

    // 401 : la création de profil est aussi protégée
    @Test
    void whenPostProfileWithoutToken_thenReturns401() throws Exception {
        mockMvc.perform(post(PROFILE_URL)
                       .contentType(MediaType.APPLICATION_JSON)
                       .content("{}"))
               .andExpect(status().isUnauthorized());

        verifyNoInteractions(userService);
    }

    // 403 : token valide mais rôle non autorisé (GUEST est ignoré par le convertisseur)
    @Test
    void whenGetProfileWithWrongRole_thenReturns403() throws Exception {
        givenValidTokenWithRoles("GUEST");

        mockMvc.perform(get(PROFILE_URL).header(HttpHeaders.AUTHORIZATION, bearer()))
               .andExpect(status().isForbidden());

        verifyNoInteractions(userService);
    }

    // 403 : token valide mais aucun rôle
    @Test
    void whenGetProfileWithNoRole_thenReturns403() throws Exception {
        givenValidTokenWithRoles();

        mockMvc.perform(get(PROFILE_URL).header(HttpHeaders.AUTHORIZATION, bearer()))
               .andExpect(status().isForbidden());

        verifyNoInteractions(userService);
    }

    // 200 : rôle USER, et l'ID Keycloak (subject) est bien transmis au service
    @Test
    void whenGetProfileWithUserRole_thenReturns200() throws Exception {
        givenValidTokenWithRoles("USER");

        mockMvc.perform(get(PROFILE_URL).header(HttpHeaders.AUTHORIZATION, bearer()))
               .andExpect(status().isOk());

        verify(userService).getProfile(SUBJECT);
    }

    // 200 : rôle ADMIN
    @Test
    void whenGetProfileWithAdminRole_thenReturns200() throws Exception {
        givenValidTokenWithRoles("ADMIN");

        mockMvc.perform(get(PROFILE_URL).header(HttpHeaders.AUTHORIZATION, bearer()))
               .andExpect(status().isOk());

        verify(userService).getProfile(SUBJECT);
    }
}