package fr.flowershop.productservice.services;

import fr.flowershop.productservice.exceptions.InvalidStockQuantityException;
import fr.flowershop.productservice.exceptions.ProductNotFoundException;
import fr.flowershop.productservice.exceptions.VariantNotFoundException;
import fr.flowershop.productservice.exceptions.VariantStockAlreadyInitializedException;
import fr.flowershop.productservice.exceptions.VariantStockConflictException;
import fr.flowershop.productservice.exceptions.VariantStockNotInitializedException;
import fr.flowershop.productservice.models.Product;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.models.VariantStock;
import fr.flowershop.productservice.repositories.ProductRepository;
import fr.flowershop.productservice.repositories.VariantRepository;
import fr.flowershop.productservice.repositories.VariantStockRepository;
import jakarta.persistence.EntityManager;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class VariantStockService {

    private static final String STOCK_PRIMARY_KEY = "variant_stocks_pkey";

    private final VariantStockRepository variantStockRepository;
    private final VariantRepository variantRepository;
    private final ProductRepository productRepository;
    private final EntityManager entityManager;

    public VariantStockService(
            VariantStockRepository variantStockRepository,
            VariantRepository variantRepository,
            ProductRepository productRepository,
            EntityManager entityManager
    ) {
        this.variantStockRepository = variantStockRepository;
        this.variantRepository = variantRepository;
        this.productRepository = productRepository;
        this.entityManager = entityManager;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public VariantStockResult initialize(UUID variantId, int quantity) {
        validateQuantity(quantity);
        VariantContext context = requireVariantContext(variantId);

        if (variantStockRepository.existsByVariantId(variantId)) {
            throw new VariantStockAlreadyInitializedException(variantId);
        }

        VariantStock stock = new VariantStock(variantId, quantity, Instant.now());
        entityManager.persist(stock);

        try {
            variantStockRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, STOCK_PRIMARY_KEY)) {
                throw new VariantStockAlreadyInitializedException(variantId, exception);
            }
            throw exception;
        }

        return toResult(stock, context);
    }

    @PreAuthorize("hasRole('ADMIN') or hasAuthority('SCOPE_product-service:read')")
    @Transactional(readOnly = true)
    public VariantStock findByVariantId(UUID variantId) {
        requireVariantContext(variantId);

        return variantStockRepository.findByVariantId(variantId)
                .orElseThrow(() -> new VariantStockNotInitializedException(variantId));
    }

    @PreAuthorize("hasRole('ADMIN') or hasAuthority('SCOPE_product-service:read')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public VariantStockResult findResultByVariantId(UUID variantId) {
        VariantContext context = requireVariantContext(variantId);
        VariantStock stock = variantStockRepository.findByVariantId(variantId)
                .orElseThrow(() -> new VariantStockNotInitializedException(variantId));

        return toResult(stock, context);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public VariantStockResult update(UUID variantId, int quantity, long expectedVersion) {
        validateQuantity(quantity);
        VariantContext context = requireVariantContext(variantId);

        VariantStock stock = variantStockRepository.findByVariantId(variantId)
                .orElseThrow(() -> new VariantStockNotInitializedException(variantId));

        if (stock.getVersion() != expectedVersion) {
            throw new VariantStockConflictException(variantId, expectedVersion);
        }

        // Serialize the capacity check with reservations and restitutions on the stock row.
        if (variantStockRepository.lockAtVersion(variantId, expectedVersion) == 0) {
            throw new VariantStockConflictException(variantId, expectedVersion,
                    new ObjectOptimisticLockingFailureException(VariantStock.class, variantId));
        }
        long restorable = variantStockRepository.findRestorableQuantity(variantId);
        if (restorable > Integer.MAX_VALUE - (long) quantity) {
            throw new InvalidStockQuantityException(quantity, restorable);
        }
        if (stock.getQuantity() == quantity) {
            return toResult(stock, context);
        }

        stock.setQuantity(quantity);
        stock.setUpdatedAt(Instant.now());

        try {
            variantStockRepository.flush();
        } catch (ObjectOptimisticLockingFailureException exception) {
            throw new VariantStockConflictException(variantId, expectedVersion, exception);
        }

        return toResult(stock, context);
    }

    @PreAuthorize("hasRole('ADMIN') or hasAuthority('SCOPE_product-service:read')")
    @Transactional(readOnly = true)
    public List<VariantStockState> findAllByProductId(UUID productId) {
        Product product = requireProduct(productId);
        List<Variant> variants = variantRepository
                .findAllByProductIdAndDeletedAtIsNullOrderBySkuAsc(productId);

        if (variants.isEmpty()) {
            return List.of();
        }

        List<UUID> variantIds = variants.stream()
                .map(Variant::getVariantId)
                .toList();
        Map<UUID, VariantStock> stocksByVariantId = variantStockRepository
                .findAllByVariantIdIn(variantIds)
                .stream()
                .collect(Collectors.toMap(VariantStock::getVariantId, Function.identity()));

        return variants.stream()
                .map(variant -> toState(variant, product, stocksByVariantId.get(variant.getVariantId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public boolean isCommerciallyAvailable(UUID variantId) {
        VariantContext context = requireVariantContext(variantId);
        VariantStock stock = variantStockRepository.findByVariantId(variantId).orElse(null);

        return isCommerciallyAvailable(context.variant(), context.product(), stock);
    }

    private VariantContext requireVariantContext(UUID variantId) {
        Variant variant = variantRepository.findByVariantIdAndDeletedAtIsNull(variantId)
                .orElseThrow(() -> new VariantNotFoundException(variantId));
        Product product = requireProduct(variant.getProductId());

        return new VariantContext(variant, product);
    }

    private Product requireProduct(UUID productId) {
        return productRepository.findByProductIdAndDeletedAtIsNull(productId)
                .orElseThrow(() -> new ProductNotFoundException(productId));
    }

    private VariantStockState toState(Variant variant, Product product, VariantStock stock) {
        return new VariantStockState(
                variant.getVariantId(),
                variant.getSku(),
                variant.isActive(),
                Optional.ofNullable(stock),
                isCommerciallyAvailable(variant, product, stock)
        );
    }

    private VariantStockResult toResult(VariantStock stock, VariantContext context) {
        return new VariantStockResult(
                stock,
                isCommerciallyAvailable(context.variant(), context.product(), stock)
        );
    }

    private boolean isCommerciallyAvailable(Variant variant, Product product, VariantStock stock) {
        return stock != null
                && stock.getQuantity() > 0
                && variant.isActive()
                && product.isActive();
    }

    private void validateQuantity(int quantity) {
        if (quantity < 0) {
            throw new InvalidStockQuantityException(quantity);
        }
    }

    private boolean hasConstraint(Throwable throwable, String constraintName) {
        Throwable current = throwable;

        while (current != null) {
            if (current instanceof ConstraintViolationException violation
                    && constraintName.equals(violation.getConstraintName())) {
                return true;
            }
            current = current.getCause();
        }

        return false;
    }

    public record VariantStockState(
            UUID variantId,
            String sku,
            boolean active,
            Optional<VariantStock> stock,
            boolean available
    ) {
    }

    public record VariantStockResult(
            VariantStock stock,
            boolean available
    ) {
    }

    private record VariantContext(Variant variant, Product product) {
    }
}
