package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.dto.StrictIntegerDeserializer;
import fr.flowershop.productservice.dto.StrictLongDeserializer;
import fr.flowershop.productservice.services.StockReconciliationCommand;
import fr.flowershop.productservice.services.StockReconciliationResult;
import fr.flowershop.productservice.exceptions.InsufficientStockException;
import fr.flowershop.productservice.exceptions.InvalidStockReservationRequestException;
import fr.flowershop.productservice.exceptions.ProductNotFoundException;
import fr.flowershop.productservice.exceptions.StockReservationNotFoundException;
import fr.flowershop.productservice.exceptions.StockReservationRequestConflictException;
import fr.flowershop.productservice.exceptions.VariantNotFoundException;
import fr.flowershop.productservice.exceptions.VariantStockNotInitializedException;
import fr.flowershop.productservice.exceptions.VariantUnavailableForReservationException;
import fr.flowershop.productservice.models.StockReservationStatus;
import fr.flowershop.productservice.services.StockReservationCommand;
import fr.flowershop.productservice.services.StockReservationLine;
import fr.flowershop.productservice.services.StockReservationResult;
import fr.flowershop.productservice.services.StockReservationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.time.Instant;

@RestController
@RequestMapping("/internal/stock-reservations")
@PreAuthorize("@stockReservationAccess.allowed(authentication)")
public class StockReservationController {
    private final StockReservationService service;

    public StockReservationController(StockReservationService service) {
        this.service = service;
    }

    @PutMapping("/{orderId}/reconcile")
    public ResponseEntity<StockReconciliationResult> reconcile(@PathVariable UUID orderId,
            @Valid @RequestBody ReconcileRequest request) {
        StockReconciliationResult result = service.reconcile(new StockReconciliationCommand(
                orderId, request.generation(), request.target(), request.expiresAt(),
                request.lines().stream()
                        .map(line -> new StockReservationLine(line.variantId(), line.quantity())).toList()));
        return ResponseEntity.status(result.result() == StockReconciliationResult.Result.APPLIED
                ? HttpStatus.OK : HttpStatus.CONFLICT).body(result);
    }

    @PutMapping("/{orderId}")
    public ResponseEntity<StockReservationResult> reserve(@PathVariable UUID orderId,
            @Valid @RequestBody Request request) {
        StockReservationResult result = service.create(new StockReservationCommand(orderId,
                request.lines().stream()
                        .map(line -> new StockReservationLine(line.variantId(), line.quantity())).toList()));
        return ResponseEntity.status(result.newlyCreated() ? HttpStatus.CREATED : HttpStatus.OK).body(result);
    }

    @PostMapping("/{orderId}/confirm")
    public ResponseEntity<StockReservationResult> confirm(@PathVariable UUID orderId) {
        StockReservationResult result = service.confirm(orderId);
        return ResponseEntity.status(result.status() == StockReservationStatus.CONFIRMED
                ? HttpStatus.OK : HttpStatus.CONFLICT).body(result);
    }

    @PostMapping("/{orderId}/release")
    public ResponseEntity<StockReservationResult> release(@PathVariable UUID orderId) {
        StockReservationResult result = service.release(orderId);
        return ResponseEntity.status(result.status() == StockReservationStatus.RELEASED
                || result.status() == StockReservationStatus.EXPIRED
                ? HttpStatus.OK : HttpStatus.CONFLICT).body(result);
    }

    @ExceptionHandler({VariantNotFoundException.class, ProductNotFoundException.class,
            VariantStockNotInitializedException.class, StockReservationNotFoundException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> missing(RuntimeException exception) {
        return Map.of("error", exception.getMessage());
    }

    @ExceptionHandler({InsufficientStockException.class, VariantUnavailableForReservationException.class,
            StockReservationRequestConflictException.class})
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> conflict(RuntimeException exception) {
        return Map.of("error", exception.getMessage());
    }

    @ExceptionHandler(InvalidStockReservationRequestException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalid(RuntimeException exception) {
        return Map.of("error", exception.getMessage());
    }

    public record Request(@NotEmpty List<@NotNull @Valid Line> lines) { }

    public record ReconcileRequest(
            @NotNull @PositiveOrZero @JsonDeserialize(using = StrictLongDeserializer.class) Long generation,
            @NotNull StockReconciliationCommand.Target target,
            @NotNull Instant expiresAt,
            @NotEmpty List<@NotNull @Valid Line> lines) { }

    public record Line(@NotNull UUID variantId,
            @NotNull @Positive @JsonDeserialize(using = StrictIntegerDeserializer.class) Integer quantity) { }
}
