package fr.flowershop.productservice.dto;

import java.util.List;

public record ProductPageResponse(
        List<ProductSearchItemResponse> products,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}