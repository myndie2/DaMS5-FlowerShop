package fr.flowershop.productservice.dto;

public record ImageStorageResponse(
        String storageKey,
        String url
) {
}