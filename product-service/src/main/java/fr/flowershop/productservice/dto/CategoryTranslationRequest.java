package fr.flowershop.productservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

// Nom d'une catégorie dans une langue existante du référentiel.
public record CategoryTranslationRequest(

        @NotNull
        UUID languageId,

        @NotBlank
        @Size(max = 100)
        String name
) {
}