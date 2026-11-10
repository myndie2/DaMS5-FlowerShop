package fr.flowershop.productservice.dto;

import java.util.UUID;

// Caractéristique retournée avec son nom dans la langue sélectionnée.
public record AttributeResponse(
        UUID attributeId,
        String code,
        boolean active,
        UUID languageId,
        String name
) {
}
