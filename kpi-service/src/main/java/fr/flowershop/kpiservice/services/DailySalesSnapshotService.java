package fr.flowershop.kpiservice.services;

import fr.flowershop.kpiservice.dto.DailySalesRanking;
import fr.flowershop.kpiservice.models.ProductSalesTotal;
import fr.flowershop.kpiservice.models.VariantSalesTotal;
import fr.flowershop.kpiservice.repositories.DailySalesSnapshotRepository;
import fr.flowershop.kpiservice.dto.DailySalesRanking.ProductSales;
import fr.flowershop.kpiservice.dto.DailySalesRanking.VariantSales;
import fr.flowershop.kpiservice.dto.DailySalesRankingResult;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;



@Service
public class DailySalesSnapshotService {

    private final DailySalesSnapshotRepository repository;

    public DailySalesSnapshotService(DailySalesSnapshotRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void saveSnapshot(DailySalesRanking ranking, Instant startedAt) {
        var date = ranking.businessDate();
        if (repository.upsertSnapshot(date, startedAt.atOffset(ZoneOffset.UTC)) == 0) {
            return;
        }

        Map<UUID, ProductSalesTotal> products = new HashMap<>();
        for (var product : ranking.products()) {
            products.put(product.productId(),
                    new ProductSalesTotal(product.label(), product.quantity()));
        }

        Map<UUID, VariantSalesTotal> variants = new HashMap<>();
        for (var variant : ranking.variants()) {
            variants.put(variant.variantId(), new VariantSalesTotal(
                    variant.productId(), variant.sku(), variant.label(), variant.quantity()));
        }

        repository.findById(date).orElseThrow().replaceTotals(products, variants);
    }

    @Transactional(readOnly = true)
    public Optional<DailySalesRankingResult> findTop(LocalDate date, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("La taille du classement doit être positive.");
        }

        return repository.findById(date).map(snapshot -> {
            var products = snapshot.getProducts().entrySet().stream()
                    .map(entry -> new ProductSales(
                            entry.getKey(),
                            entry.getValue().getLabel(),
                            entry.getValue().getQuantity()))
                    .sorted(Comparator.comparingLong(ProductSales::quantity).reversed()
                            .thenComparing(ProductSales::productId))
                    .limit(limit)
                    .toList();

            var variants = snapshot.getVariants().entrySet().stream()
                    .map(entry -> {
                        var total = entry.getValue();
                        return new VariantSales(
                                entry.getKey(), total.getProductId(),
                                total.getSku(), total.getLabel(), total.getQuantity());
                    })
                    .sorted(Comparator.comparingLong(VariantSales::quantity).reversed()
                            .thenComparing(VariantSales::variantId))
                    .limit(limit)
                    .toList();

            return new DailySalesRankingResult(
                    snapshot.getRefreshedAt(),
                    new DailySalesRanking(date, products, variants));
        });
    }
}