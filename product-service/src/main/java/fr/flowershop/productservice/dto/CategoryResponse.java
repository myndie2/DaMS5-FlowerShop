package fr.flowershop.productservice.dto;

import java.util.UUID;

// Catégorie retournée avec son nom dans la langue sélectionnée.
public record CategoryResponse(
        UUID categoryId,
        boolean active,
        UUID languageId,
        String name
) {
}