package fr.flowershop.productservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// Données nécessaires pour créer une caractéristique.
// Son identifiant est généré par le serveur et elle est active par défaut.
public record AttributeRequest(

        @NotBlank
        @Size(min = 2, max = 50)
        @Pattern(regexp = "^[A-Z0-9_]{2,50}$")
        String code,

        @NotEmpty
        List<@NotNull @Valid AttributeTranslationRequest> translations
) {

    // Vérifie qu'une même langue n'apparaît pas plusieurs fois dans la liste des traductions.
    @AssertTrue(message = "A language cannot appear more than once")
    public boolean isLanguagesUnique() {
        if (translations == null) {
            return true;
        }
        Set<UUID> languageIds = new HashSet<>();
        for (AttributeTranslationRequest translation : translations) {
            if (translation != null && translation.languageId() != null) {
                if (!languageIds.add(translation.languageId())) {
                    return false;
                }
            }
        }
        return true;
    }
}
