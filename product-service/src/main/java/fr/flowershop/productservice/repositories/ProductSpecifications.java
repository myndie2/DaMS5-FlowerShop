package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.dto.ProductAttributeFilter;
import fr.flowershop.productservice.dto.ProductSearchCriteria;
import fr.flowershop.productservice.dto.ProductSort;
import fr.flowershop.productservice.models.Attribute;
import fr.flowershop.productservice.models.Category;
import fr.flowershop.productservice.models.Product;
import fr.flowershop.productservice.models.ProductCategory;
import fr.flowershop.productservice.models.ProductTranslation;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.models.VariantAttribute;
import fr.flowershop.productservice.models.VariantPrice;
import fr.flowershop.productservice.models.VariantStock;
import fr.flowershop.productservice.models.Vat;
import jakarta.persistence.criteria.CommonAbstractCriteria;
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

    // Administrative lookup also finds inactive products and inactive variant SKUs.
    public static Specification<Product> administrative(
            ProductSearchCriteria criteria, UUID languageId, Boolean active
    ) {
        return (product, query, builder) -> {
            Root<ProductTranslation> translation = query.from(ProductTranslation.class);
            List<Predicate> conditions = new ArrayList<>();
            conditions.add(builder.isNull(product.get("deletedAt")));
            conditions.add(builder.equal(translation.get("id").get("productId"), product.get("productId")));
            conditions.add(builder.equal(translation.get("id").get("languageId"), languageId));
            if (active != null) {
                conditions.add(builder.equal(product.get("active"), active));
            }
            if (criteria.search() != null && !criteria.search().isBlank()) {
                conditions.add(builder.greaterThan(builder.locate(builder.lower(translation.get("name")),
                        builder.lower(builder.literal(criteria.search().strip()))), 0));
            }
            if (criteria.categoryId() != null) {
                conditions.add(hasCategory(product, query, builder, criteria.categoryId(), false));
            }
            if (criteria.sku() != null) {
                Subquery<Integer> skuQuery = query.subquery(Integer.class);
                Root<Variant> variant = skuQuery.from(Variant.class);
                skuQuery.select(builder.literal(1)).where(
                        builder.equal(variant.get("productId"), product.get("productId")),
                        builder.isNull(variant.get("deletedAt")),
                        builder.equal(variant.get("sku"), criteria.sku().strip().toUpperCase(Locale.ROOT))
                );
                conditions.add(builder.exists(skuQuery));
            }
            if (!Long.class.equals(query.getResultType())) {
                applyOrdering(query, builder, product, translation, criteria);
            }
            return builder.and(conditions.toArray(new Predicate[0]));
        };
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
                        criteria.categoryId(),
                        true
                ));
            }

            boolean priceSort = isPriceSort(criteria.sort());

            if (criteria.sku() != null
                    || !criteria.attributes().isEmpty()
                    || criteria.inStock()
                    || criteria.minPrice() != null
                    || criteria.maxPrice() != null
                    || priceSort) {
                conditions.add(hasMatchingVariant(
                        product,
                        query,
                        builder,
                        criteria,
                        priceSort
                ));
            }

            if (!Long.class.equals(query.getResultType())) {
                applyOrdering(query, builder, product, translation, criteria);
            }

            return builder.and(conditions.toArray(new Predicate[0]));
        };
    }

    private static boolean isPriceSort(ProductSort sort) {
        return sort == ProductSort.PRICE_ASC || sort == ProductSort.PRICE_DESC;
    }

    private static Predicate hasCategory(
            Root<Product> product,
            CriteriaQuery<?> query,
            CriteriaBuilder builder,
            UUID categoryId,
            boolean publicOnly
    ) {
        Subquery<Integer> categoryQuery = query.subquery(Integer.class);
        Root<ProductCategory> association =
                categoryQuery.from(ProductCategory.class);

        List<Predicate> conditions = new ArrayList<>(List.of(
                builder.equal(association.get("id").get("productId"), product.get("productId")),
                builder.equal(association.get("id").get("categoryId"), categoryId)
        ));
        if (publicOnly) {
            Root<Category> category = categoryQuery.from(Category.class);
            conditions.add(builder.equal(category.get("categoryId"), association.get("id").get("categoryId")));
            conditions.add(builder.isTrue(category.get("active")));
            conditions.add(builder.isNull(category.get("deletedAt")));
        }
        categoryQuery.select(builder.literal(1)).where(conditions.toArray(Predicate[]::new));

        return builder.exists(categoryQuery);
    }

    private static Predicate hasMatchingVariant(
            Root<Product> product,
            CriteriaQuery<?> query,
            CriteriaBuilder builder,
            ProductSearchCriteria criteria,
            boolean requirePrice
    ) {
        Subquery<Integer> variantQuery = query.subquery(Integer.class);
        Root<Variant> variant = variantQuery.from(Variant.class);

        List<Predicate> conditions = matchingVariantConditions(
                product, variant, variantQuery, builder, criteria
        );

        // Un tri par prix exclut les variantes sans prix initialisé.
        if (requirePrice
                || criteria.minPrice() != null
                || criteria.maxPrice() != null) {
            conditions.add(hasPriceInRange(
                    product, variant, variantQuery, builder, criteria
            ));
        }

        variantQuery.select(builder.literal(1));
        variantQuery.where(conditions.toArray(new Predicate[0]));

        return builder.exists(variantQuery);
    }

    // Conditions partagées par la sélection et le calcul du prix minimum.
    private static List<Predicate> matchingVariantConditions(
            Root<Product> product,
            Root<Variant> variant,
            Subquery<?> variantQuery,
            CriteriaBuilder builder,
            ProductSearchCriteria criteria
    ) {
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

        for (ProductAttributeFilter filter : criteria.attributes()) {
            conditions.add(hasAttribute(
                    variant, variantQuery, builder, filter
            ));
        }

        return conditions;
    }

    private static Predicate hasAttribute(
            Root<Variant> variant,
            Subquery<?> parentQuery,
            CriteriaBuilder builder,
            ProductAttributeFilter filter
    ) {
        Subquery<Integer> attributeQuery =
                parentQuery.subquery(Integer.class);

        Root<VariantAttribute> value =
                attributeQuery.from(VariantAttribute.class);
        Root<Attribute> attribute = attributeQuery.from(Attribute.class);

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

        return builder.exists(attributeQuery);
    }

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

    // Une seule définition du calcul TTC pour les filtres et les tris.
    private static Expression<BigDecimal> amountTtc(
            CriteriaBuilder builder,
            Root<VariantPrice> price,
            Root<Vat> vat
    ) {
        Expression<BigDecimal> multiplier = builder.sum(
                builder.literal(BigDecimal.ONE),
                builder.prod(
                        vat.<BigDecimal>get("rate"),
                        builder.literal(new BigDecimal("0.01"))
                )
        );

        return builder.function(
                "round",
                BigDecimal.class,
                builder.prod(price.<BigDecimal>get("amountHt"), multiplier),
                builder.literal(2)
        );
    }

    private static void addPriceBounds(
            List<Predicate> conditions,
            CriteriaBuilder builder,
            Expression<BigDecimal> amount,
            ProductSearchCriteria criteria
    ) {
        if (criteria.minPrice() != null) {
            conditions.add(builder.greaterThanOrEqualTo(amount, criteria.minPrice()));
        }

        if (criteria.maxPrice() != null) {
            conditions.add(builder.lessThanOrEqualTo(amount, criteria.maxPrice()));
        }
    }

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

        List<Predicate> conditions = new ArrayList<>();
        conditions.add(builder.equal(price.get("variantId"), variant.get("variantId")));
        conditions.add(builder.equal(vat.get("vatId"), product.get("vatId")));
        addPriceBounds(conditions, builder, amountTtc(builder, price, vat), criteria);

        priceQuery.select(builder.literal(1));
        priceQuery.where(conditions.toArray(new Predicate[0]));

        return builder.exists(priceQuery);
    }

    // Minimum des prix des variantes satisfaisant tous les filtres.
    public static Subquery<BigDecimal> minimumMatchingPrice(
            Root<Product> product,
            CommonAbstractCriteria parentQuery,
            CriteriaBuilder builder,
            ProductSearchCriteria criteria
    ) {
        Subquery<BigDecimal> priceQuery = parentQuery.subquery(BigDecimal.class);
        Root<Variant> variant = priceQuery.from(Variant.class);
        Root<VariantPrice> price = priceQuery.from(VariantPrice.class);
        Root<Vat> vat = priceQuery.from(Vat.class);

        List<Predicate> conditions = matchingVariantConditions(
                product, variant, priceQuery, builder, criteria
        );

        conditions.add(builder.equal(price.get("variantId"), variant.get("variantId")));
        conditions.add(builder.equal(vat.get("vatId"), product.get("vatId")));

        Expression<BigDecimal> amount = amountTtc(builder, price, vat);
        addPriceBounds(conditions, builder, amount, criteria);

        priceQuery.select(builder.min(amount));
        priceQuery.where(conditions.toArray(new Predicate[0]));

        return priceQuery;
    }

    private static void applyOrdering(
            CriteriaQuery<?> query,
            CriteriaBuilder builder,
            Root<Product> product,
            Root<ProductTranslation> translation,
            ProductSearchCriteria criteria
    ) {
        Expression<String> name = builder.lower(translation.get("name"));

        switch (criteria.sort()) {
            case NAME_ASC -> query.orderBy(
                    builder.asc(name), builder.asc(product.get("productId"))
            );
            case NAME_DESC -> query.orderBy(
                    builder.desc(name), builder.asc(product.get("productId"))
            );
            case PRICE_ASC -> query.orderBy(
                    builder.asc(minimumMatchingPrice(product, query, builder, criteria)),
                    builder.asc(product.get("productId"))
            );
            case PRICE_DESC -> query.orderBy(
                    builder.desc(minimumMatchingPrice(product, query, builder, criteria)),
                    builder.asc(product.get("productId"))
            );
        }
    }
}
