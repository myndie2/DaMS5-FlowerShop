package fr.flowershop.productservice.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ProductVatUpdateRequest(
        @NotNull UUID vatId
) {
}