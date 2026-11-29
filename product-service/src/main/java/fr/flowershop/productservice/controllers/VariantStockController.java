package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.dto.ProductVariantStockResponse;
import fr.flowershop.productservice.dto.VariantStockCreateRequest;
import fr.flowershop.productservice.dto.VariantStockResponse;
import fr.flowershop.productservice.dto.VariantStockUpdateRequest;
import fr.flowershop.productservice.exceptions.InvalidStockQuantityException;
import fr.flowershop.productservice.exceptions.ProductNotFoundException;
import fr.flowershop.productservice.exceptions.VariantNotFoundException;
import fr.flowershop.productservice.exceptions.VariantStockAlreadyInitializedException;
import fr.flowershop.productservice.exceptions.VariantStockConflictException;
import fr.flowershop.productservice.exceptions.VariantStockNotInitializedException;
import fr.flowershop.productservice.models.VariantStock;
import fr.flowershop.productservice.services.VariantStockService;
import fr.flowershop.productservice.services.VariantStockService.VariantStockResult;
import fr.flowershop.productservice.services.VariantStockService.VariantStockState;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class VariantStockController {

    private final VariantStockService variantStockService;

    public VariantStockController(VariantStockService variantStockService) {
        this.variantStockService = variantStockService;
    }

    @PostMapping("/variants/{variantId}/stock")
    @ResponseStatus(HttpStatus.CREATED)
    public VariantStockResponse initialize(
            @PathVariable UUID variantId,
            @Valid @RequestBody VariantStockCreateRequest request
    ) {
        VariantStockResult result = variantStockService.initialize(variantId, request.quantity());
        return toResponse(result);
    }

    @GetMapping("/variants/{variantId}/stock")
    public VariantStockResponse findByVariantId(@PathVariable UUID variantId) {
        VariantStockResult result = variantStockService.findResultByVariantId(variantId);
        return toResponse(result);
    }

    @PutMapping("/variants/{variantId}/stock")
    public VariantStockResponse update(
            @PathVariable UUID variantId,
            @Valid @RequestBody VariantStockUpdateRequest request
    ) {
        VariantStockResult result = variantStockService.update(
                variantId,
                request.quantity(),
                request.expectedVersion()
        );
        return toResponse(result);
    }

    @GetMapping("/products/{productId}/variants/stocks")
    public List<ProductVariantStockResponse> findAllByProductId(@PathVariable UUID productId) {
        return variantStockService.findAllByProductId(productId).stream()
                .map(this::toProductResponse)
                .toList();
    }

    private VariantStockResponse toResponse(VariantStockResult result) {
        return toResponse(result.stock(), result.available());
    }

    private VariantStockResponse toResponse(VariantStock stock, boolean available) {
        return new VariantStockResponse(
                stock.getVariantId(),
                stock.getQuantity(),
                stock.getUpdatedAt(),
                stock.getVersion(),
                available
        );
    }

    private ProductVariantStockResponse toProductResponse(VariantStockState state) {
        VariantStock stock = state.stock().orElse(null);

        return new ProductVariantStockResponse(
                state.variantId(),
                state.sku(),
                state.active(),
                stock != null,
                stock == null ? null : stock.getQuantity(),
                stock == null ? null : stock.getUpdatedAt(),
                stock == null ? null : stock.getVersion(),
                state.available()
        );
    }

    @ExceptionHandler({
            VariantNotFoundException.class,
            ProductNotFoundException.class,
            VariantStockNotInitializedException.class
    })
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> handleNotFound(RuntimeException exception) {
        return Map.of("error", exception.getMessage());
    }

    @ExceptionHandler({
            VariantStockAlreadyInitializedException.class,
            VariantStockConflictException.class
    })
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> handleConflict(RuntimeException exception) {
        return Map.of("code", exception instanceof VariantStockAlreadyInitializedException
                ? "ALREADY_INITIALIZED" : "VERSION_CONFLICT", "error", exception.getMessage());
    }

    @ExceptionHandler(InvalidStockQuantityException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleInvalidQuantity(InvalidStockQuantityException exception) {
        return Map.of("code", exception.getCode(), "error", exception.getMessage());
    }
}
