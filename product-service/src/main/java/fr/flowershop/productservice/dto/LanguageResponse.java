package fr.flowershop.productservice.dto;

import java.util.UUID;

public record LanguageResponse(
        UUID languageId,
        String code,
        String name
) {
}