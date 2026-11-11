package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.dto.ProductSearchCriteria;
import fr.flowershop.productservice.models.Product;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class ProductPriceSummaryRepository {

    private final EntityManager entityManager;

    public ProductPriceSummaryRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    // Charge les prix minimums de toute la page en une requête.
    public Map<UUID, BigDecimal> findMinimumPrices(
            List<UUID> productIds,
            ProductSearchCriteria criteria
    ) {
        if (productIds.isEmpty()) {
            return Map.of();
        }

        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = builder.createTupleQuery();
        Root<Product> product = query.from(Product.class);

        // Réutilise le calcul et les conditions employés pour le tri.
        query.select(builder.tuple(
                product.get("productId"),
                ProductSpecifications.minimumMatchingPrice(
                        product, query, builder, criteria
                )
        ));
        query.where(product.get("productId").in(productIds));

        Map<UUID, BigDecimal> prices = new HashMap<>();

        for (Tuple row : entityManager.createQuery(query).getResultList()) {
            BigDecimal amount = row.get(1, BigDecimal.class);

            if (amount != null) {
                prices.put(row.get(0, UUID.class), amount);
            }
        }

        return prices;
    }
}