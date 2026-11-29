package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.dto.VariantPriceCreateRequest;
import fr.flowershop.productservice.dto.VariantPriceResponse;
import fr.flowershop.productservice.dto.VariantPriceUpdateRequest;
import fr.flowershop.productservice.exceptions.InvalidVariantPriceAmountException;
import fr.flowershop.productservice.exceptions.VariantPriceAlreadyInitializedException;
import fr.flowershop.productservice.exceptions.VariantPriceConflictException;
import fr.flowershop.productservice.exceptions.VariantPriceNotInitializedException;
import fr.flowershop.productservice.exceptions.VariantPriceProductNotFoundException;
import fr.flowershop.productservice.exceptions.VariantPriceVariantNotFoundException;
import fr.flowershop.productservice.exceptions.VariantPriceVatNotFoundException;
import fr.flowershop.productservice.services.VariantPriceService;
import fr.flowershop.productservice.services.VariantPriceService.VariantPriceResult;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class VariantPriceController {

    private final VariantPriceService variantPriceService;

    public VariantPriceController(VariantPriceService variantPriceService) {
        this.variantPriceService = variantPriceService;
    }

    @PostMapping("/variants/{variantId}/price")
    @ResponseStatus(HttpStatus.CREATED)
    public VariantPriceResponse initialize(
            @PathVariable UUID variantId,
            @Valid @RequestBody VariantPriceCreateRequest request
    ) {
        return toResponse(variantPriceService.initialize(variantId, request.amountHt()));
    }

    @GetMapping("/variants/{variantId}/price")
    public VariantPriceResponse findByVariantId(@PathVariable UUID variantId,
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return toResponse(includeInactive ? variantPriceService.findAdministrativePrice(variantId)
                : variantPriceService.findResultByVariantId(variantId));
    }

    @PutMapping("/variants/{variantId}/price")
    public VariantPriceResponse update(
            @PathVariable UUID variantId,
            @Valid @RequestBody VariantPriceUpdateRequest request
    ) {
        return toResponse(variantPriceService.update(
                variantId,
                request.amountHt(),
                request.expectedVersion()
        ));
    }

    @GetMapping("/products/{productId}/variants/prices")
    public List<VariantPriceResponse> findAllByProductId(@PathVariable UUID productId,
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return (includeInactive ? variantPriceService.findAdministrativeProductPrices(productId)
                : variantPriceService.findAllByProductId(productId)).stream()
                .map(this::toResponse)
                .toList();
    }

    private VariantPriceResponse toResponse(VariantPriceResult result) {
        return new VariantPriceResponse(
                result.price().getVariantId(),
                result.price().getAmountHt(),
                result.vatId(),
                result.vatRate(),
                result.amountTtc(),
                result.currency(),
                result.price().getUpdatedAt(),
                result.price().getVersion()
        );
    }

    @ExceptionHandler({
            VariantPriceVariantNotFoundException.class,
            VariantPriceProductNotFoundException.class,
            VariantPriceVatNotFoundException.class,
            VariantPriceNotInitializedException.class
    })
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> handleNotFound(RuntimeException exception) {
        return Map.of("error", exception.getMessage());
    }

    @ExceptionHandler({
            VariantPriceAlreadyInitializedException.class,
            VariantPriceConflictException.class
    })
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> handleConflict(RuntimeException exception) {
        return Map.of("code", exception instanceof VariantPriceAlreadyInitializedException
                ? "ALREADY_INITIALIZED" : "VERSION_CONFLICT", "error", exception.getMessage());
    }

    @ExceptionHandler(InvalidVariantPriceAmountException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleInvalidAmount(InvalidVariantPriceAmountException exception) {
        return Map.of("error", exception.getMessage());
    }
}
