package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.dto.ProductAttributeFilter;
import fr.flowershop.productservice.dto.ProductSearchCriteria;
import fr.flowershop.productservice.dto.ProductSort;
import fr.flowershop.productservice.models.Attribute;
import fr.flowershop.productservice.models.Product;
import fr.flowershop.productservice.models.ProductCategory;
import fr.flowershop.productservice.models.ProductTranslation;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.models.VariantAttribute;
import fr.flowershop.productservice.models.VariantPrice;
import fr.flowershop.productservice.models.VariantStock;
import fr.flowershop.productservice.models.Vat;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;


import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.math.BigDecimal;

public final class ProductSpecifications {

    private ProductSpecifications() {
    }

    // Construit les conditions du catalogue public.
    public static Specification<Product> matching(ProductSearchCriteria criteria, UUID languageId) {
        return (product, query, builder) -> {
            Root<ProductTranslation> translation = query.from(ProductTranslation.class);

            List<Predicate> conditions = new ArrayList<>();

            // Le catalogue public exclut les produits inactifs et supprimés.
            conditions.add(builder.isTrue(product.get("active")));
            conditions.add(builder.isNull(product.get("deletedAt")));

            // Une seule traduction par produit et langue : aucun doublon.
            conditions.add(builder.equal(
                    translation.get("id").get("productId"),
                    product.get("productId")
            ));
            conditions.add(builder.equal(
                    translation.get("id").get("languageId"),
                    languageId
            ));

            if (criteria.search() != null && !criteria.search().isBlank()) {
                // LOCATE traite les caractères % et _ comme du texte.
                conditions.add(builder.greaterThan(
                        builder.locate(
                                builder.lower(translation.get("name")),
                                builder.lower(
                                        builder.literal(criteria.search().strip())
                                )
                        ),
                        0
                ));
            }

            if (criteria.categoryId() != null) {
                conditions.add(hasCategory(
                        product,
                        query,
                        builder,
                        criteria.categoryId()
                ));
            }

            if (criteria.sku() != null
                    || !criteria.attributes().isEmpty()
                    || criteria.minPrice() != null
                    || criteria.maxPrice() != null
                    || criteria.inStock()) {
                conditions.add(hasMatchingVariant(
                        product,
                        query,
                        builder,
                        criteria
                ));
            }

            if (!Long.class.equals(query.getResultType())) {
                applyOrdering(query, builder, product, translation, criteria.sort());
            }

            return builder.and(conditions.toArray(new Predicate[0]));
        };
    }

    private static Predicate hasCategory(
            Root<Product> product,
            CriteriaQuery<?> query,
            CriteriaBuilder builder,
            UUID categoryId
    ) {
        Subquery<Integer> categoryQuery = query.subquery(Integer.class);
        Root<ProductCategory> association =
                categoryQuery.from(ProductCategory.class);

        categoryQuery.select(builder.literal(1));
        categoryQuery.where(
                builder.equal(
                        association.get("id").get("productId"),
                        product.get("productId")
                ),
                builder.equal(
                        association.get("id").get("categoryId"),
                        categoryId
                )
        );

        return builder.exists(categoryQuery);
    }

    private static Predicate hasMatchingVariant(
            Root<Product> product,
            CriteriaQuery<?> query,
            CriteriaBuilder builder,
            ProductSearchCriteria criteria
    ) {
        Subquery<Integer> variantQuery = query.subquery(Integer.class);
        Root<Variant> variant = variantQuery.from(Variant.class);

        List<Predicate> conditions = new ArrayList<>();

        conditions.add(builder.equal(
                variant.get("productId"),
                product.get("productId")
        ));
        conditions.add(builder.isTrue(variant.get("active")));
        conditions.add(builder.isNull(variant.get("deletedAt")));

        if (criteria.sku() != null) {
            conditions.add(builder.equal(
                    variant.get("sku"),
                    criteria.sku().strip().toUpperCase(Locale.ROOT)
            ));
        }

        if (criteria.inStock()) {
            conditions.add(hasStock(variant, variantQuery, builder));
        }

        if (criteria.minPrice() != null || criteria.maxPrice() != null) {
            conditions.add(hasPriceInRange(
                    product,
                    variant,
                    variantQuery,
                    builder,
                    criteria
            ));
        }

        for (ProductAttributeFilter filter : criteria.attributes()) {
            Subquery<Integer> attributeQuery =
                    variantQuery.subquery(Integer.class);

            Root<VariantAttribute> value =
                    attributeQuery.from(VariantAttribute.class);
            Root<Attribute> attribute =
                    attributeQuery.from(Attribute.class);

            attributeQuery.select(builder.literal(1));
            attributeQuery.where(
                    builder.equal(
                            value.get("id").get("variantId"),
                            variant.get("variantId")
                    ),
                    builder.equal(
                            value.get("id").get("attributeId"),
                            attribute.get("attributeId")
                    ),
                    builder.equal(
                            attribute.get("attributeId"),
                            filter.attributeId()
                    ),
                    builder.isTrue(attribute.get("active")),
                    builder.isNull(attribute.get("deletedAt")),
                    builder.equal(
                            builder.lower(value.get("value")),
                            builder.lower(builder.literal(filter.value().strip()))
                    )
            );

            conditions.add(builder.exists(attributeQuery));
        }

        variantQuery.select(builder.literal(1));
        variantQuery.where(conditions.toArray(new Predicate[0]));

        return builder.exists(variantQuery);
    }

    // Un stock absent ou nul ne correspond pas au filtre "en stock".
    private static Predicate hasStock(
            Root<Variant> variant,
            Subquery<?> parentQuery,
            CriteriaBuilder builder
    ) {
        Subquery<Integer> stockQuery = parentQuery.subquery(Integer.class);
        Root<VariantStock> stock = stockQuery.from(VariantStock.class);

        stockQuery.select(builder.literal(1));
        stockQuery.where(
                builder.equal(
                        stock.get("variantId"),
                        variant.get("variantId")
                ),
                builder.greaterThan(stock.<Integer>get("quantity"), 0)
        );

        return builder.exists(stockQuery);
    }

    // Compare les bornes au TTC arrondi à deux décimales.
    private static Predicate hasPriceInRange(
            Root<Product> product,
            Root<Variant> variant,
            Subquery<?> parentQuery,
            CriteriaBuilder builder,
            ProductSearchCriteria criteria
    ) {
        Subquery<Integer> priceQuery = parentQuery.subquery(Integer.class);
        Root<VariantPrice> price = priceQuery.from(VariantPrice.class);
        Root<Vat> vat = priceQuery.from(Vat.class);

        // TTC = HT × (1 + taux de TVA / 100).
        Expression<BigDecimal> vatMultiplier = builder.sum(
                builder.literal(BigDecimal.ONE),
                builder.prod(
                        vat.<BigDecimal>get("rate"),
                        builder.literal(new BigDecimal("0.01"))
                )
        );

        Expression<BigDecimal> amountTtc = builder.function(
                "round",
                BigDecimal.class,
                builder.prod(
                        price.<BigDecimal>get("amountHt"),
                        vatMultiplier
                ),
                builder.literal(2)
        );

        List<Predicate> conditions = new ArrayList<>();

        conditions.add(builder.equal(
                price.get("variantId"),
                variant.get("variantId")
        ));
        conditions.add(builder.equal(
                vat.get("vatId"),
                product.get("vatId")
        ));

        if (criteria.minPrice() != null) {
            conditions.add(builder.greaterThanOrEqualTo(
                    amountTtc,
                    criteria.minPrice()
            ));
        }

        if (criteria.maxPrice() != null) {
            conditions.add(builder.lessThanOrEqualTo(
                    amountTtc,
                    criteria.maxPrice()
            ));
        }

        priceQuery.select(builder.literal(1));
        priceQuery.where(conditions.toArray(new Predicate[0]));

        return builder.exists(priceQuery);
    }

    private static void applyOrdering(
            CriteriaQuery<?> query,
            CriteriaBuilder builder,
            Root<Product> product,
            Root<ProductTranslation> translation,
            ProductSort sort
    ) {
        Expression<String> name = builder.lower(translation.get("name"));

        switch (sort) {
            case NAME_ASC -> query.orderBy(
                    builder.asc(name),
                    builder.asc(product.get("productId"))
            );
            case NAME_DESC -> query.orderBy(
                    builder.desc(name),
                    builder.asc(product.get("productId"))
            );
        }
    }
}