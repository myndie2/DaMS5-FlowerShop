package fr.flowershop.productservice.services;

import fr.flowershop.productservice.exceptions.InvalidVariantPriceAmountException;
import fr.flowershop.productservice.exceptions.VariantPriceAlreadyInitializedException;
import fr.flowershop.productservice.exceptions.VariantPriceConflictException;
import fr.flowershop.productservice.exceptions.VariantPriceNotInitializedException;
import fr.flowershop.productservice.exceptions.VariantPriceProductNotFoundException;
import fr.flowershop.productservice.exceptions.VariantPriceVariantNotFoundException;
import fr.flowershop.productservice.exceptions.VariantPriceVatNotFoundException;
import fr.flowershop.productservice.models.Product;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.models.VariantPrice;
import fr.flowershop.productservice.models.Vat;
import fr.flowershop.productservice.dto.VariantOfferResponse;
import fr.flowershop.productservice.models.VariantStock;
import fr.flowershop.productservice.repositories.VariantStockRepository;
import fr.flowershop.productservice.repositories.ProductRepository;
import fr.flowershop.productservice.repositories.VariantPriceRepository;
import fr.flowershop.productservice.repositories.VariantRepository;
import fr.flowershop.productservice.repositories.VatRepository;
import jakarta.persistence.EntityManager;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class VariantPriceService {

    private static final String PRICE_PRIMARY_KEY = "variant_prices_pkey";
    private static final String CURRENCY = "EUR";

    private final VariantPriceRepository variantPriceRepository;
    private final VariantRepository variantRepository;
    private final ProductRepository productRepository;
    private final VatRepository vatRepository;
    private final EntityManager entityManager;
    private final VariantStockRepository stockRepository;

    public VariantPriceService(
            VariantPriceRepository variantPriceRepository,
            VariantRepository variantRepository,
            ProductRepository productRepository,
            VatRepository vatRepository,
            EntityManager entityManager,
            VariantStockRepository stockRepository
    ) {
        this.variantPriceRepository = variantPriceRepository;
        this.variantRepository = variantRepository;
        this.productRepository = productRepository;
        this.vatRepository = vatRepository;
        this.entityManager = entityManager;
        this.stockRepository = stockRepository;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public VariantPriceResult initialize(UUID variantId, BigDecimal amountHt) {
        validateAmount(amountHt);
        PriceContext context = requirePriceContext(variantId);

        if (variantPriceRepository.existsByVariantId(variantId)) {
            throw new VariantPriceAlreadyInitializedException(variantId);
        }

        VariantPrice price = new VariantPrice(variantId, amountHt, Instant.now());
        entityManager.persist(price);

        try {
            variantPriceRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, PRICE_PRIMARY_KEY)) {
                throw new VariantPriceAlreadyInitializedException(variantId, exception);
            }
            throw exception;
        }

        return toResult(price, context);
    }

    @PreAuthorize("hasRole('ADMIN') or hasAuthority('SCOPE_product-service:read')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public VariantPriceResult findResultByVariantId(UUID variantId) {
        return findPrice(variantId, false);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public VariantPriceResult findAdministrativePrice(UUID variantId) {
        return findPrice(variantId, true);
    }

    private VariantPriceResult findPrice(UUID variantId, boolean includeInactive) {
        PriceContext context = requirePriceContext(variantId);
        if (!includeInactive) {
            ensurePubliclyVisible(context);
        }
        VariantPrice price = variantPriceRepository.findByVariantId(variantId)
                .orElseThrow(() -> new VariantPriceNotInitializedException(variantId));

        return toResult(price, context);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public VariantPriceResult update(UUID variantId, BigDecimal amountHt, long expectedVersion) {
        validateAmount(amountHt);
        PriceContext context = requirePriceContext(variantId);
        VariantPrice price = variantPriceRepository.findByVariantId(variantId)
                .orElseThrow(() -> new VariantPriceNotInitializedException(variantId));

        if (price.getVersion() != expectedVersion) {
            throw new VariantPriceConflictException(variantId, expectedVersion);
        }

        if (price.getAmountHt().compareTo(amountHt) == 0) {
            int matchedRows = variantPriceRepository.verifyVersionForUnchangedAmount(
                    variantId,
                    expectedVersion
            );
            if (matchedRows == 0) {
                throw new VariantPriceConflictException(variantId, expectedVersion);
            }
            return toResult(price, context);
        }

        price.setAmountHt(amountHt);
        price.setUpdatedAt(Instant.now());

        try {
            variantPriceRepository.flush();
        } catch (ObjectOptimisticLockingFailureException exception) {
            throw new VariantPriceConflictException(variantId, expectedVersion, exception);
        }

        return toResult(price, context);
    }

    @PreAuthorize("hasRole('ADMIN') or hasAuthority('SCOPE_product-service:read')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<VariantPriceResult> findAllByProductId(UUID productId) {
        return findProductPrices(productId, false);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<VariantPriceResult> findAdministrativeProductPrices(UUID productId) {
        return findProductPrices(productId, true);
    }

    private List<VariantPriceResult> findProductPrices(UUID productId, boolean includeInactive) {
        Product product = requireProduct(productId);
        if (!includeInactive && !product.isActive()) {
            throw new VariantPriceProductNotFoundException(productId);
        }

        Vat vat = requireVat(product.getVatId());
        List<Variant> variants = includeInactive
                ? variantRepository.findAllByProductIdAndDeletedAtIsNullOrderBySkuAsc(productId)
                : variantRepository.findAllByProductIdAndActiveTrueAndDeletedAtIsNullOrderBySkuAsc(productId);

        if (variants.isEmpty()) {
            return List.of();
        }

        List<UUID> variantIds = variants.stream().map(Variant::getVariantId).toList();
        Map<UUID, VariantPrice> pricesByVariantId = variantPriceRepository
                .findAllByVariantIdIn(variantIds)
                .stream()
                .collect(Collectors.toMap(VariantPrice::getVariantId, Function.identity()));

        return variants.stream()
                .map(variant -> pricesByVariantId.get(variant.getVariantId()))
                .filter(price -> price != null)
                .map(price -> toResult(price, product, vat))
                .toList();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<VariantOfferResponse> findPublicOffersByProductId(UUID productId) {
        Product product = requireProduct(productId);
        if (!product.isActive()) {
            throw new VariantPriceProductNotFoundException(productId);
        }
        Vat vat = requireVat(product.getVatId());
        List<Variant> variants = variantRepository
                .findAllByProductIdAndActiveTrueAndDeletedAtIsNullOrderBySkuAsc(productId);
        if (variants.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = variants.stream().map(Variant::getVariantId).toList();
        Map<UUID, VariantPrice> prices = variantPriceRepository.findAllByVariantIdIn(ids).stream()
                .collect(Collectors.toMap(VariantPrice::getVariantId, Function.identity()));
        Map<UUID, VariantStock> stocks = stockRepository.findAllByVariantIdIn(ids).stream()
                .collect(Collectors.toMap(VariantStock::getVariantId, Function.identity()));
        return variants.stream().map(variant -> {
            VariantPrice price = prices.get(variant.getVariantId());
            VariantStock stock = stocks.get(variant.getVariantId());
            return new VariantOfferResponse(
                    variant.getVariantId(),
                    price == null ? null : calculateAmountTtc(price.getAmountHt(), vat.getRate()),
                    CURRENCY,
                    price != null && stock != null && stock.getQuantity() > 0
            );
        }).toList();
    }

    private PriceContext requirePriceContext(UUID variantId) {
        Variant variant = variantRepository.findByVariantIdAndDeletedAtIsNull(variantId)
                .orElseThrow(() -> new VariantPriceVariantNotFoundException(variantId));
        Product product = requireProduct(variant.getProductId());
        Vat vat = requireVat(product.getVatId());

        return new PriceContext(variant, product, vat);
    }

    private Product requireProduct(UUID productId) {
        return productRepository.findByProductIdAndDeletedAtIsNull(productId)
                .orElseThrow(() -> new VariantPriceProductNotFoundException(productId));
    }

    private Vat requireVat(UUID vatId) {
        Vat vat = vatRepository.findById(vatId)
                .orElseThrow(() -> new VariantPriceVatNotFoundException(vatId));
        BigDecimal rate = vat.getRate();

        if (!VatService.isValidRate(rate)) {
            throw new VariantPriceVatNotFoundException(vatId);
        }

        return vat;
    }

    private void ensurePubliclyVisible(PriceContext context) {
        if (!context.variant().isActive()) {
            throw new VariantPriceVariantNotFoundException(context.variant().getVariantId());
        }
        if (!context.product().isActive()) {
            throw new VariantPriceProductNotFoundException(context.product().getProductId());
        }
    }

    private VariantPriceResult toResult(VariantPrice price, PriceContext context) {
        return toResult(price, context.product(), context.vat());
    }

    private VariantPriceResult toResult(VariantPrice price, Product product, Vat vat) {
        return new VariantPriceResult(
                price,
                product.getVatId(),
                vat.getRate(),
                calculateAmountTtc(price.getAmountHt(), vat.getRate())
        );
    }

    private BigDecimal calculateAmountTtc(BigDecimal amountHt, BigDecimal vatRate) {
        return amountHt.multiply(BigDecimal.ONE.add(vatRate.movePointLeft(2)))
                .setScale(2, RoundingMode.HALF_UP);
    }

    private void validateAmount(BigDecimal amountHt) {
        if (amountHt == null || amountHt.signum() < 0 || amountHt.scale() > 2
                || amountHt.precision() - amountHt.scale() > 10) {
            throw new InvalidVariantPriceAmountException(amountHt);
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

    public record VariantPriceResult(
            VariantPrice price,
            UUID vatId,
            BigDecimal vatRate,
            BigDecimal amountTtc
    ) {
        public String currency() {
            return CURRENCY;
        }
    }

    private record PriceContext(Variant variant, Product product, Vat vat) {
    }
}
