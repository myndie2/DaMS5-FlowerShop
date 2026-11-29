package fr.flowershop.userservice.services;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@Component
public class KeycloakAdminClient {

    private static final Logger log = LoggerFactory.getLogger(KeycloakAdminClient.class);

    private final RestClient restClient;
    private final String serverUrl;
    private final String realm;
    private final String clientId;
    private final String clientSecret;
    private final String defaultRole;

    public KeycloakAdminClient(
            RestClient.Builder restClientBuilder,
            @Value("${flowershop.keycloak.server-url:http://localhost:8080/auth}") String serverUrl,
            @Value("${flowershop.keycloak.realm:flowershop}") String realm,
            @Value("${flowershop.keycloak.admin.client-id:user-service-admin}") String clientId,
            @Value("${flowershop.keycloak.admin.client-secret:}") String clientSecret,
            @Value("${flowershop.keycloak.default-role:USER}") String defaultRole) {
        this.restClient = restClientBuilder.build();
        this.serverUrl = stripTrailingSlash(serverUrl);
        this.realm = realm;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.defaultRole = defaultRole;
    }

    public String createUser(String email, String firstName, String lastName, String password) {
        String accessToken = fetchServiceToken();

        Map<String, Object> userPayload = Map.of(
            "username", email,
            "email", email,
            "firstName", firstName,
            "lastName", lastName,
            "enabled", true,
            "emailVerified", true,
            "credentials", List.of(Map.of(
                "type", "password",
                "value", password,
                "temporary", false
            ))
        );

        ResponseEntity<Void> response;
        try {
            response = restClient.post()
                .uri(serverUrl + "/admin/realms/{realm}/users", realm)
                .headers(headers -> {
                    headers.setBearerAuth(accessToken);
                    headers.setContentType(MediaType.APPLICATION_JSON);
                })
                .body(userPayload)
                .retrieve()
                .toBodilessEntity();
        } catch (HttpClientErrorException.Conflict ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Un compte existe déjà avec cet e-mail.");
        } catch (HttpClientErrorException ex) {
            log.error("Erreur Keycloak lors de la création utilisateur ({}): {}", ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Impossible de créer le compte sur le serveur d'identité.");
        }

        String userId = extractUserIdFromLocation(response.getHeaders().getLocation());
        try {
            assignDefaultRealmRole(accessToken, userId);
        } catch (Exception ex) {
            deleteUser(userId);
            if (ex instanceof ResponseStatusException rse) {
                throw rse;
            }
            log.error("Erreur Keycloak lors de l'attribution du rôle {} à l'utilisateur {}", defaultRole, userId, ex);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Impossible d'attribuer le rôle par défaut sur Keycloak.");
        }
        return userId;
    }

    public void deleteUser(String userId) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        try {
            String accessToken = fetchServiceToken();
            restClient.delete()
                .uri(serverUrl + "/admin/realms/{realm}/users/{userId}", realm, userId)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .retrieve()
                .toBodilessEntity();
        } catch (Exception ex) {
            log.error("Échec du rollback Keycloak pour l'utilisateur {}", userId, ex);
        }
    }

    private String fetchServiceToken() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);

        @SuppressWarnings("unchecked")
        Map<String, Object> tokenResponse = restClient.post()
            .uri(serverUrl + "/realms/{realm}/protocol/openid-connect/token", realm)
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(Map.class);

        Object token = tokenResponse != null ? tokenResponse.get("access_token") : null;
        if (!(token instanceof String accessToken) || accessToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Authentification technique Keycloak impossible.");
        }
        return accessToken;
    }

    private void assignDefaultRealmRole(String accessToken, String userId) {
        @SuppressWarnings("unchecked")
        Map<String, Object> roleRepresentation = restClient.get()
            .uri(serverUrl + "/admin/realms/{realm}/roles/{roleName}", realm, defaultRole)
            .headers(headers -> headers.setBearerAuth(accessToken))
            .retrieve()
            .body(Map.class);

        if (roleRepresentation == null || roleRepresentation.get("id") == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Rôle par défaut introuvable dans Keycloak.");
        }

        restClient.post()
            .uri(serverUrl + "/admin/realms/{realm}/users/{userId}/role-mappings/realm", realm, userId)
            .headers(headers -> {
                headers.setBearerAuth(accessToken);
                headers.setContentType(MediaType.APPLICATION_JSON);
            })
            .body(List.of(roleRepresentation))
            .retrieve()
            .toBodilessEntity();
    }

    private static String extractUserIdFromLocation(URI location) {
        if (location == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Réponse Keycloak incomplète lors de la création du compte.");
        }
        String path = location.getPath();
        int idx = path.lastIndexOf('/');
        if (idx < 0 || idx == path.length() - 1) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Identifiant utilisateur Keycloak manquant.");
        }
        return path.substring(idx + 1);
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
