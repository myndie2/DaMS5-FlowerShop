package fr.flowershop.productservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

// Une caractéristique et la valeur recherchée sur une variante.
public record ProductAttributeFilter(
        @NotNull UUID attributeId,
        @NotBlank @Size(max = 255) String value
) {
}