package fr.flowershop.productservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

// Données nécessaires pour créer une catégorie.
// Son identifiant est généré par le serveur et elle est active par défaut.
public record CategoryRequest(

        // Le service vérifiera la présence des quatre langues attendues, leur existence dans le référentiel et l'absence de doublons.
        @NotEmpty
        List<@NotNull @Valid CategoryTranslationRequest> translations
) {
}