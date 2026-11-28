package fr.flowershop.kpiservice.services;

import fr.flowershop.kpiservice.clients.ProductStockKpiClient;
import fr.flowershop.kpiservice.dto.ProductVariantStock;
import fr.flowershop.kpiservice.dto.VariantStockObservation;
import fr.flowershop.kpiservice.models.VariantStockState;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class StockAvailabilityCollector {

    private final ProductStockKpiClient productClient;
    private final int lowStockThreshold;

    public StockAvailabilityCollector(
            ProductStockKpiClient productClient,
            @Value("${kpi.stock.low-stock-threshold:5}") int lowStockThreshold) {
        if (lowStockThreshold < 0) {
            throw new IllegalArgumentException("Le seuil de stock faible doit être positif ou nul.");
        }
        this.productClient = productClient;
        this.lowStockThreshold = lowStockThreshold;
    }

    public List<VariantStockObservation> collect() {
        Set<UUID> productIds = new LinkedHashSet<>();
        int totalPages = 1;

        for (int page = 0; ; page++) {
            var response = productClient.findPublicProducts(page);
            response.products().forEach(product -> productIds.add(product.productId()));

            if (page == 0) {
                totalPages = response.totalPages();
            }
            if (page + 1 >= totalPages) {
                break;
            }
        }

        var observations = new ArrayList<VariantStockObservation>();

        for (UUID productId : productIds) {
            for (ProductVariantStock stock : productClient.findVariantStocks(productId)) {
                if (stock.active()) {
                    observations.add(new VariantStockObservation(
                            productId, stock.variantId(), stock.sku(),
                            stock.quantity(), classify(stock)));
                }
            }
        }

        return List.copyOf(observations);
    }

    private VariantStockState classify(ProductVariantStock stock) {
        if (!stock.initialized()) {
            return VariantStockState.NOT_INITIALIZED;
        }
        if (!stock.available()) {
            return VariantStockState.UNAVAILABLE;
        }
        if (stock.quantity() != null && stock.quantity() <= lowStockThreshold) {
            return VariantStockState.LOW_STOCK;
        }
        return VariantStockState.AVAILABLE;
    }
}