package fr.flowershop.productservice.services;

import fr.flowershop.productservice.exceptions.InsufficientStockException;
import fr.flowershop.productservice.exceptions.ProductNotFoundException;
import fr.flowershop.productservice.exceptions.StockReservationRequestConflictException;
import fr.flowershop.productservice.exceptions.VariantNotFoundException;
import fr.flowershop.productservice.exceptions.VariantStockNotInitializedException;
import fr.flowershop.productservice.exceptions.VariantUnavailableForReservationException;
import fr.flowershop.productservice.models.Product;
import fr.flowershop.productservice.models.StockReservation;
import fr.flowershop.productservice.models.StockReservationItem;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.models.VariantStock;
import fr.flowershop.productservice.repositories.ProductRepository;
import fr.flowershop.productservice.repositories.StockReservationItemRepository;
import fr.flowershop.productservice.repositories.StockReservationRepository;
import fr.flowershop.productservice.repositories.VariantRepository;
import fr.flowershop.productservice.repositories.VariantStockRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class StockReservationService {

    private final StockReservationRepository reservationRepository;
    private final StockReservationItemRepository reservationItemRepository;
    private final VariantStockRepository variantStockRepository;
    private final VariantRepository variantRepository;
    private final ProductRepository productRepository;
    private final StockReservationCommandNormalizer commandNormalizer;
    private final StockReservationFingerprintCalculator fingerprintCalculator;
    private final Clock clock;
    private final Duration reservationDuration;

    public StockReservationService(
            StockReservationRepository reservationRepository,
            StockReservationItemRepository reservationItemRepository,
            VariantStockRepository variantStockRepository,
            VariantRepository variantRepository,
            ProductRepository productRepository,
            StockReservationCommandNormalizer commandNormalizer,
            StockReservationFingerprintCalculator fingerprintCalculator,
            Clock clock,
            @Value("${flowershop.stock-reservations.duration:PT15M}")
            Duration reservationDuration
    ) {
        if (reservationDuration.isZero() || reservationDuration.isNegative()) {
            throw new IllegalArgumentException("Stock reservation duration must be positive");
        }

        this.reservationRepository = reservationRepository;
        this.reservationItemRepository = reservationItemRepository;
        this.variantStockRepository = variantStockRepository;
        this.variantRepository = variantRepository;
        this.productRepository = productRepository;
        this.commandNormalizer = commandNormalizer;
        this.fingerprintCalculator = fingerprintCalculator;
        this.clock = clock;
        this.reservationDuration = reservationDuration;
    }

    @Transactional
    public StockReservationResult create(StockReservationCommand command) {
        StockReservationCommand normalizedCommand = commandNormalizer.normalize(command);
        String fingerprint = fingerprintCalculator.calculate(normalizedCommand);
        Instant createdAt = clock.instant();
        Instant expiresAt = createdAt.plus(reservationDuration);

        int insertedRows = reservationRepository.insertReservedIfAbsent(
                normalizedCommand.orderId(),
                fingerprint,
                createdAt,
                expiresAt
        );

        StockReservation reservation = reservationRepository
                .findByOrderIdForUpdate(normalizedCommand.orderId())
                .orElseThrow(() -> new IllegalStateException(
                        "Reservation was not found after atomic insertion"
                ));

        if (!reservation.getRequestFingerprint().equals(fingerprint)) {
            throw new StockReservationRequestConflictException(normalizedCommand.orderId());
        }

        if (insertedRows == 0) {
            return toExistingResult(reservation);
        }

        List<StockReservationLine> lines = normalizedCommand.lines();
        validateCatalog(lines);

        List<UUID> variantIds = lines.stream()
                .map(StockReservationLine::variantId)
                .toList();
        List<VariantStock> stocks = variantStockRepository
                .findAllByVariantIdInForUpdate(variantIds);
        Map<UUID, VariantStock> stocksByVariantId = stocks.stream()
                .collect(Collectors.toMap(VariantStock::getVariantId, Function.identity()));

        validateStocks(lines, stocksByVariantId);

        for (StockReservationLine line : lines) {
            VariantStock stock = stocksByVariantId.get(line.variantId());
            stock.setQuantity(stock.getQuantity() - line.quantity());
            stock.setUpdatedAt(createdAt);
        }

        List<StockReservationItem> items = lines.stream()
                .map(line -> new StockReservationItem(
                        reservation.getOrderId(),
                        line.variantId(),
                        line.quantity()
                ))
                .toList();
        reservationItemRepository.saveAllAndFlush(items);

        return new StockReservationResult(
                reservation.getOrderId(),
                reservation.getStatus(),
                reservation.getCreatedAt(),
                reservation.getExpiresAt(),
                lines,
                true
        );
    }

    private void validateCatalog(List<StockReservationLine> lines) {
        List<UUID> variantIds = lines.stream()
                .map(StockReservationLine::variantId)
                .toList();
        Map<UUID, Variant> variantsById = variantRepository.findAllById(variantIds)
                .stream()
                .collect(Collectors.toMap(Variant::getVariantId, Function.identity()));

        for (UUID variantId : variantIds) {
            Variant variant = variantsById.get(variantId);
            if (variant == null || variant.getDeletedAt() != null) {
                throw new VariantNotFoundException(variantId);
            }
        }

        List<UUID> productIds = variantsById.values().stream()
                .map(Variant::getProductId)
                .distinct()
                .toList();
        Map<UUID, Product> productsById = productRepository.findAllById(productIds)
                .stream()
                .collect(Collectors.toMap(Product::getProductId, Function.identity()));

        for (UUID variantId : variantIds) {
            Variant variant = variantsById.get(variantId);
            Product product = productsById.get(variant.getProductId());

            if (product == null || product.getDeletedAt() != null) {
                throw new ProductNotFoundException(variant.getProductId());
            }
            if (!variant.isActive() || !product.isActive()) {
                throw new VariantUnavailableForReservationException(variantId);
            }
        }
    }

    private void validateStocks(
            List<StockReservationLine> lines,
            Map<UUID, VariantStock> stocksByVariantId
    ) {
        for (StockReservationLine line : lines) {
            VariantStock stock = stocksByVariantId.get(line.variantId());

            if (stock == null) {
                throw new VariantStockNotInitializedException(line.variantId());
            }
            if (stock.getQuantity() < line.quantity()) {
                throw new InsufficientStockException(
                        line.variantId(),
                        line.quantity(),
                        stock.getQuantity()
                );
            }
        }
    }

    private StockReservationResult toExistingResult(StockReservation reservation) {
        List<StockReservationLine> lines = reservationItemRepository
                .findAllByIdOrderIdOrderByIdVariantIdAsc(reservation.getOrderId())
                .stream()
                .map(item -> new StockReservationLine(
                        item.getId().getVariantId(),
                        item.getQuantity()
                ))
                .toList();

        return new StockReservationResult(
                reservation.getOrderId(),
                reservation.getStatus(),
                reservation.getCreatedAt(),
                reservation.getExpiresAt(),
                lines,
                false
        );
    }
}
