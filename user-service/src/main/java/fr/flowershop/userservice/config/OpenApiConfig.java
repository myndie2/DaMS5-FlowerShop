package fr.flowershop.userservice.config;

import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;

@Configuration
@OpenAPIDefinition(
        info = @Info(title = "User Service API", version = "v1", description = "Documentation de l'API de gestion des profils et adresses (FlowerShop)"),
        security = @SecurityRequirement(name = "bearerAuth") // Applique la sécurité à tous les endpoints par défaut
)
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT",
        description = "Entrez votre token JWT fourni par Keycloak"
)
public class OpenApiConfig {
}