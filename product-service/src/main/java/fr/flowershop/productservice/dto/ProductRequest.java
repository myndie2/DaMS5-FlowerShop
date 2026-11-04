package fr.flowershop.productservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public record ProductRequest(
        @NotNull UUID vatId,
        @NotNull List<@NotNull UUID> categoryIds,
        @NotEmpty List<@NotNull @Valid ProductTranslationRequest> translations
) {
}