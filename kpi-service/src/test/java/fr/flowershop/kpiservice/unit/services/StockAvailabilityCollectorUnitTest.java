package fr.flowershop.kpiservice.unit.services;

import fr.flowershop.kpiservice.clients.ProductStockKpiClient;
import fr.flowershop.kpiservice.dto.ProductVariantStock;
import fr.flowershop.kpiservice.dto.PublicCatalogPage;
import fr.flowershop.kpiservice.dto.PublicCatalogProduct;
import fr.flowershop.kpiservice.dto.VariantStockObservation;
import fr.flowershop.kpiservice.models.VariantStockState;
import fr.flowershop.kpiservice.services.StockAvailabilityCollector;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StockAvailabilityCollectorUnitTest {

    private static final UUID FIRST_PRODUCT = new UUID(0, 1);
    private static final UUID SECOND_PRODUCT = new UUID(0, 2);

    private final ProductStockKpiClient client = mock(ProductStockKpiClient.class);
    private final StockAvailabilityCollector collector = new StockAvailabilityCollector(client, 5);

    @Test
    void readsBothPagesAndClassifiesOnlyActiveVariants() {
        when(client.findPublicProducts(0)).thenReturn(
                new PublicCatalogPage(List.of(new PublicCatalogProduct(FIRST_PRODUCT)), 2));
        when(client.findPublicProducts(1)).thenReturn(new PublicCatalogPage(List.of(
                new PublicCatalogProduct(FIRST_PRODUCT),
                new PublicCatalogProduct(SECOND_PRODUCT)), 2));

        when(client.findVariantStocks(FIRST_PRODUCT)).thenReturn(List.of(
                new ProductVariantStock(new UUID(0, 11), "ROSE-12", true, true, 8, true),
                new ProductVariantStock(new UUID(0, 12), "ROSE-24", true, true, 5, true),
                new ProductVariantStock(new UUID(0, 13), "ROSE-48", false, true, 0, false)));
        when(client.findVariantStocks(SECOND_PRODUCT)).thenReturn(List.of(
                new ProductVariantStock(new UUID(0, 21), "TULIPE-12", true, true, 0, false),
                new ProductVariantStock(new UUID(0, 22), "TULIPE-24", true, false, null, false)));

        assertEquals(List.of(
                new VariantStockObservation(FIRST_PRODUCT, new UUID(0, 11),
                        "ROSE-12", 8, VariantStockState.AVAILABLE),
                new VariantStockObservation(FIRST_PRODUCT, new UUID(0, 12),
                        "ROSE-24", 5, VariantStockState.LOW_STOCK),
                new VariantStockObservation(SECOND_PRODUCT, new UUID(0, 21),
                        "TULIPE-12", 0, VariantStockState.UNAVAILABLE),
                new VariantStockObservation(SECOND_PRODUCT, new UUID(0, 22),
                        "TULIPE-24", null, VariantStockState.NOT_INITIALIZED)
        ), collector.collect());

        verify(client).findVariantStocks(FIRST_PRODUCT);
    }

    @Test
    void failsTheWholeCollectionWhenAStockRequestFails() {
        when(client.findPublicProducts(0)).thenReturn(new PublicCatalogPage(List.of(
                new PublicCatalogProduct(FIRST_PRODUCT),
                new PublicCatalogProduct(SECOND_PRODUCT)), 1));
        when(client.findVariantStocks(FIRST_PRODUCT)).thenReturn(List.of(
                new ProductVariantStock(new UUID(0, 11), "ROSE-12", true, true, 8, true)));
        when(client.findVariantStocks(SECOND_PRODUCT))
                .thenThrow(new IllegalStateException("ProductService indisponible"));

        assertThrows(IllegalStateException.class, collector::collect);
    }
}