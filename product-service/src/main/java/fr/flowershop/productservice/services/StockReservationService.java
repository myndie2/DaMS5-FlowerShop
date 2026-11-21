package fr.flowershop.productservice.services;

import fr.flowershop.productservice.exceptions.InsufficientStockException;
import fr.flowershop.productservice.exceptions.StockReservationNotFoundException;
import fr.flowershop.productservice.models.StockReservationStatus;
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
import fr.flowershop.productservice.repositories.StockReconciliationRepository;
import fr.flowershop.productservice.exceptions.InvalidStockReservationRequestException;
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
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import static fr.flowershop.productservice.services.StockReconciliationResult.Code;
import static fr.flowershop.productservice.services.StockReconciliationResult.Result;
import static fr.flowershop.productservice.services.StockReconciliationCommand.Target;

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
    private final StockReconciliationRepository reconciliationRepository;
    private final Duration maximumDuration;

    public StockReservationService(
            StockReservationRepository reservationRepository,
            StockReservationItemRepository reservationItemRepository,
            VariantStockRepository variantStockRepository,
            VariantRepository variantRepository,
            ProductRepository productRepository,
            StockReservationCommandNormalizer commandNormalizer,
            StockReservationFingerprintCalculator fingerprintCalculator,
            Clock clock,
            StockReconciliationRepository reconciliationRepository,
            @Value("${flowershop.stock-reservations.maximum-duration:PT30M}") Duration maximumDuration,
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
        if (maximumDuration.isZero() || maximumDuration.isNegative()) {
            throw new IllegalArgumentException("Maximum reservation duration must be positive");
        }
        this.reconciliationRepository = reconciliationRepository;
        this.maximumDuration = maximumDuration;
    }

    @Transactional
    public StockReservationResult create(StockReservationCommand command) {
        command = commandNormalizer.normalize(command);
        requireHistoricalProtocol(command.orderId());
        return createAt(command, clock.instant().plus(reservationDuration), false);
    }

    private StockReservationResult createAt(StockReservationCommand command, Instant expiresAt,
            boolean persistRejection) {
        StockReservationCommand normalizedCommand = commandNormalizer.normalize(command);
        String fingerprint = fingerprintCalculator.calculate(normalizedCommand);
        Instant createdAt = clock.instant();
        if (!expiresAt.isAfter(createdAt)) {
            throw new InvalidStockReservationRequestException("expiration must be after reservation creation");
        }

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
            expireIfDue(reservation);
            return toExistingResult(reservation);
        }

        List<StockReservationLine> lines = normalizedCommand.lines();

        List<UUID> variantIds = lines.stream()
                .map(StockReservationLine::variantId)
                .toList();
        List<VariantStock> stocks = variantStockRepository
                .findAllByVariantIdInForUpdate(variantIds);
        Map<UUID, VariantStock> stocksByVariantId = stocks.stream()
                .collect(Collectors.toMap(VariantStock::getVariantId, Function.identity()));

        try {
            validateCatalog(lines);
            validateStocks(lines, stocksByVariantId);
        } catch (InsufficientStockException | VariantNotFoundException | ProductNotFoundException
                | VariantUnavailableForReservationException | VariantStockNotInitializedException exception) {
            if (!persistRejection) {
                throw exception;
            }
            reservation.setStatus(StockReservationStatus.REJECTED);
            reservation.setRejectedAt(createdAt);
            reservation.setFailureCode(exception instanceof InsufficientStockException
                    ? "INSUFFICIENT_STOCK" : "STOCK_UNAVAILABLE");
            return toExistingResult(reservation);
        }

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

    @Transactional
    public StockReservationResult confirm(UUID orderId) {
        requireHistoricalProtocol(orderId);
        return confirmPhysical(orderId);
    }

    private StockReservationResult confirmPhysical(UUID orderId) {
        StockReservation reservation = requireReservation(orderId);
        Instant now = expireIfDue(reservation);
        if (reservation.getStatus() == StockReservationStatus.RESERVED) {
            reservation.setStatus(StockReservationStatus.CONFIRMED);
            reservation.setConfirmedAt(now);
            reservation.setUpdatedAt(now);
        }
        return toExistingResult(reservation);
    }

    @Transactional
    public StockReservationResult release(UUID orderId) {
        requireHistoricalProtocol(orderId);
        return releasePhysical(orderId);
    }

    private StockReservationResult releasePhysical(UUID orderId) {
        StockReservation reservation = requireReservation(orderId);
        expireIfDue(reservation);
        if (reservation.getStatus() == StockReservationStatus.RESERVED) {
            restoreStock(reservation);
            Instant now = clock.instant();
            reservation.setStatus(StockReservationStatus.RELEASED);
            reservation.setReleasedAt(now);
            reservation.setUpdatedAt(now);
        }
        return toExistingResult(reservation);
    }

    @Transactional
    public int expireBatch(int batchSize) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("Expiration batch size must be positive");
        }
        List<StockReservation> reservations = reservationRepository
                .findExpiredReservedForUpdate(clock.instant(), batchSize);
        // All stock locks in the batch follow the same UUID order as reservation creation.
        List<UUID> variantIds = reservations.stream()
                .flatMap(reservation -> reservationItemRepository
                        .findAllByIdOrderIdOrderByIdVariantIdAsc(reservation.getOrderId()).stream())
                .map(item -> item.getId().getVariantId()).distinct().toList();
        if (!variantIds.isEmpty()) {
            variantStockRepository.findAllByVariantIdInForUpdate(variantIds);
        }
        reservations.forEach(this::expireIfDue);
        return reservations.size();
    }

    @Transactional
    public StockReconciliationResult reconcile(StockReconciliationCommand command) {
        if (command == null || command.generation() < 0 || command.target() == null
                || command.expiresAt() == null || command.expiresAt().getNano() % 1000 != 0
                || command.expiresAt().isBefore(Instant.EPOCH)) {
            throw new InvalidStockReservationRequestException(
                    "generation, target and a microsecond-precision expiration are required");
        }
        StockReservationCommand normalized = commandNormalizer.normalize(
                new StockReservationCommand(command.orderId(), command.lines()));
        String reservationFingerprint = fingerprintCalculator.calculate(normalized);
        String fingerprint = reconciliationFingerprint(command, reservationFingerprint);
        var previous = reconciliationRepository.lock(command.orderId(), true, clock.instant());
        if (previous.generation() == null && command.expiresAt().isAfter(clock.instant().plus(maximumDuration))) {
            throw new InvalidStockReservationRequestException("expiration exceeds maximum reservation duration");
        }
        StockReservation reservation = reservationRepository.findByOrderIdForUpdate(command.orderId()).orElse(null);
        StockReservationStatus status = reservation == null ? StockReservationStatus.RELEASED : reservation.getStatus();
        if (!previous.reconciled()) {
            return rejected(command, status, Code.IDEMPOTENCY_CONFLICT);
        }
        if (previous.generation() != null) {
            if (command.generation() < previous.generation()) {
                return rejected(command, status, Code.STALE_GENERATION);
            }
            if (command.generation() == previous.generation() && !fingerprint.equals(previous.fingerprint())) {
                return rejected(command, status, Code.IDEMPOTENCY_CONFLICT);
            }
            if (!reservationFingerprint.equals(previous.reservationFingerprint())
                    || !command.expiresAt().equals(previous.expiresAt())) {
                return rejected(command, status, Code.IDEMPOTENCY_CONFLICT);
            }
            if (reservation == null && "RELEASED".equals(previous.target()) && command.target() != Target.RELEASED) {
                return rejected(command, status, Code.RESERVATION_TERMINAL);
            }
        }
        if (reservation != null) {
            expireIfDue(reservation);
        }
        if (command.target() == Target.RESERVED && reservation == null) {
            Instant now = clock.instant();
            if (!command.expiresAt().isAfter(now)) {
                return rejected(command, StockReservationStatus.EXPIRED, Code.RESERVATION_EXPIRED);
            }
            if (command.expiresAt().isAfter(now.plus(maximumDuration))) {
                throw new InvalidStockReservationRequestException("expiration exceeds maximum reservation duration");
            }
            createAt(normalized, command.expiresAt(), true);
            reservation = requireReservation(command.orderId());
        } else if (command.target() == Target.CONFIRMED) {
            if (reservation == null) {
                return rejected(command, StockReservationStatus.REJECTED, Code.STOCK_UNAVAILABLE);
            }
            confirmPhysical(command.orderId());
        } else if (command.target() == Target.RELEASED && reservation != null) {
            releasePhysical(command.orderId());
        }
        status = reservation == null ? StockReservationStatus.RELEASED : reservation.getStatus();
        StockReconciliationResult response;
        if (command.target() == Target.RESERVED && status == StockReservationStatus.REJECTED) {
            Result result = "INSUFFICIENT_STOCK".equals(reservation.getFailureCode())
                    ? Result.INSUFFICIENT_STOCK : Result.REJECTED;
            response = new StockReconciliationResult(command.orderId(), command.generation(), command.target(),
                    status, result, command.expiresAt(), Code.STOCK_UNAVAILABLE);
        } else if (satisfies(command.target(), status)) {
            response = new StockReconciliationResult(command.orderId(), command.generation(), command.target(),
                    status, Result.APPLIED, command.expiresAt(), null);
        } else {
            Code code = status == StockReservationStatus.CONFIRMED ? Code.ALREADY_CONFIRMED
                    : status == StockReservationStatus.EXPIRED ? Code.RESERVATION_EXPIRED : Code.RESERVATION_TERMINAL;
            return rejected(command, status, code);
        }
        reconciliationRepository.accept(command.orderId(), command.generation(), command.target().name(),
                fingerprint, reservationFingerprint, command.expiresAt(), clock.instant());
        reservationRepository.flush();
        return response;
    }

    private boolean satisfies(Target target, StockReservationStatus status) {
        return target.name().equals(status.name()) || target == Target.RELEASED
                && (status == StockReservationStatus.EXPIRED || status == StockReservationStatus.REJECTED);
    }

    private StockReconciliationResult rejected(StockReconciliationCommand command,
            StockReservationStatus status, Code code) {
        return new StockReconciliationResult(command.orderId(), command.generation(), command.target(),
                status, Result.REJECTED, command.expiresAt(), code);
    }

    private String reconciliationFingerprint(StockReconciliationCommand command, String linesFingerprint) {
        String canonical = linesFingerprint + "\n" + command.generation() + "\n"
                + command.target() + "\n" + command.expiresAt();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private void requireHistoricalProtocol(UUID orderId) {
        if (reconciliationRepository.lock(orderId, false, clock.instant()).reconciled()) {
            throw new StockReservationRequestConflictException(orderId);
        }
    }

    private StockReservation requireReservation(UUID orderId) {
        return reservationRepository.findByOrderIdForUpdate(orderId)
                .orElseThrow(() -> new StockReservationNotFoundException(orderId));
    }

    private Instant expireIfDue(StockReservation reservation) {
        Instant now = clock.instant();
        if (reservation.getStatus() == StockReservationStatus.RESERVED
                && !reservation.getExpiresAt().isAfter(now)) {
            restoreStock(reservation);
            reservation.setStatus(StockReservationStatus.EXPIRED);
            reservation.setExpiredAt(now);
            reservation.setUpdatedAt(now);
        }
        return now;
    }

    private void restoreStock(StockReservation reservation) {
        List<StockReservationItem> items = reservationItemRepository
                .findAllByIdOrderIdOrderByIdVariantIdAsc(reservation.getOrderId());
        Map<UUID, VariantStock> stocks = variantStockRepository.findAllByVariantIdInForUpdate(
                items.stream().map(item -> item.getId().getVariantId()).toList())
                .stream().collect(Collectors.toMap(VariantStock::getVariantId, Function.identity()));
        for (StockReservationItem item : items) {
            VariantStock stock = stocks.get(item.getId().getVariantId());
            if (stock == null) {
                throw new IllegalStateException("Reserved stock row is missing");
            }
            stock.setQuantity(Math.addExact(stock.getQuantity(), item.getQuantity()));
            stock.setUpdatedAt(clock.instant());
        }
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
