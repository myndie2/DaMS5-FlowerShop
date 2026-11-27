package fr.flowershop.kpiservice.dto;

import java.util.List;

public record PublicCatalogPage(
        List<PublicCatalogProduct> products,
        int totalPages
) {
}