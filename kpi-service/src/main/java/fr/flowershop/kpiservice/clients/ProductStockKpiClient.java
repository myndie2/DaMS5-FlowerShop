package fr.flowershop.kpiservice.clients;

import fr.flowershop.kpiservice.dto.ProductVariantStock;
import fr.flowershop.kpiservice.dto.PublicCatalogPage;
import java.util.List;
import java.util.UUID;

public interface ProductStockKpiClient {

    List<ProductVariantStock> findVariantStocks(UUID productId);

    PublicCatalogPage findPublicProducts(int page);
}