package fr.flowershop.productservice.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public record ProductImageOrderRequest(
        @NotNull List<@NotNull UUID> imageIds
) {
}