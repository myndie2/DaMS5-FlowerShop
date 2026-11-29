package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.exceptions.DuplicateVariantSkuException;
import fr.flowershop.productservice.dto.VariantAttributeResponse;
import fr.flowershop.productservice.dto.VariantAttributesUpdateRequest;
import fr.flowershop.productservice.dto.VariantCreatedResponse;
import fr.flowershop.productservice.dto.VariantCreateRequest;
import fr.flowershop.productservice.dto.VariantDetailResponse;
import fr.flowershop.productservice.dto.VariantResponse;
import fr.flowershop.productservice.dto.VariantUpdateRequest;
import fr.flowershop.productservice.exceptions.VariantConflictException;
import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.services.LanguageService;
import fr.flowershop.productservice.services.VariantService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@RestController
public class VariantController {

    private static final Logger LOGGER = LoggerFactory.getLogger(VariantController.class);

    private final VariantService variantService;
    private final LanguageService languageService;

    public VariantController(
            VariantService variantService,
            LanguageService languageService
    ) {
        this.variantService = variantService;
        this.languageService = languageService;
    }

    // Crée une variante pour un produit existant et retourne son identifiant.
    @PostMapping("/products/{productId}/variants")
    @ResponseStatus(HttpStatus.CREATED)
    public VariantCreatedResponse create(
            @PathVariable UUID productId,
            @Valid @RequestBody VariantCreateRequest request
    ) {
        VariantCreatedResponse response = variantService.create(productId, request)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Product not found"
                ));
        LOGGER.info("Variant created: variantId={}, productId={}", response.variantId(), productId);
        return response;
    }

    // Liste les variantes d'un produit.
    @GetMapping("/products/{productId}/variants")
    public List<VariantResponse> findAllByProductId(
            @PathVariable UUID productId,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        return variantService.findAllByProductId(productId, includeInactive)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Product not found"
                ));
    }

    // Consulte une variante par son identifiant unique.
    @GetMapping("/variants/{variantId}")
    public VariantResponse findById(
            @PathVariable UUID variantId,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        return variantService.findById(variantId, includeInactive)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Variant not found"
                ));
    }

    // Modifie atomiquement le SKU et, si fournis, les attributs.
    @PutMapping("/variants/{variantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(
            @PathVariable UUID variantId,
            @Valid @RequestBody VariantUpdateRequest request
    ) {
        if (!variantService.update(variantId, request)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Variant not found"
            );
        }
    }

    // Active ou désactive une variante sans effacer ses données.
    @PatchMapping("/variants/{variantId}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setActive(
            @PathVariable UUID variantId,
            @RequestParam boolean active,
            @RequestParam @PositiveOrZero long expectedVersion
    ) {
        if (!variantService.setActive(variantId, active, expectedVersion)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Variant not found"
            );
        }
    }

    // Supprime logiquement une variante.
    @DeleteMapping("/variants/{variantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID variantId, @RequestParam @PositiveOrZero long expectedVersion) {
        if (!variantService.delete(variantId, expectedVersion)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Variant not found"
            );
        }
    }

    // Associe ou remplace l'ensemble des caractéristiques d'une variante.
    @PutMapping("/variants/{variantId}/attributes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateAttributes(
            @PathVariable UUID variantId,
            @Valid @RequestBody VariantAttributesUpdateRequest request
    ) {
        if (!variantService.updateAttributes(variantId, request)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Variant not found"
            );
        }
    }

    // Consulte les caractéristiques associées à une variante dans la langue demandée.
    @GetMapping("/variants/{variantId}/attributes")
    public List<VariantAttributeResponse> findAttributes(
            @PathVariable UUID variantId,
            @RequestHeader(name = "Accept-Language", defaultValue = "fr") String acceptLanguage,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        String languageCode = selectLanguage(acceptLanguage);

        return variantService.findAttributesByVariantId(variantId, languageCode, includeInactive)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Variant not found"
                ));
    }

    // Retire une caractéristique spécifique d'une variante.
    @DeleteMapping("/variants/{variantId}/attributes/{attributeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeAttribute(
            @PathVariable UUID variantId,
            @PathVariable UUID attributeId
    ) {
        if (!variantService.removeAttribute(variantId, attributeId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Variant or attribute association not found"
            );
        }
    }

    // Consulte toutes les variantes d'un produit avec leurs caractéristiques sans requête N+1.
    @GetMapping("/products/{productId}/variants/attributes")
    public List<VariantDetailResponse> findAllWithAttributesByProductId(
            @PathVariable UUID productId,
            @RequestHeader(name = "Accept-Language", defaultValue = "fr") String acceptLanguage,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        String languageCode = selectLanguage(acceptLanguage);

        return variantService.findAllWithAttributesByProductId(productId, languageCode, includeInactive)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Product not found"
                ));
    }

    // Sélectionne une langue disponible selon les préférences HTTP.
    private String selectLanguage(String acceptLanguage) {
        List<String> availableCodes = new ArrayList<>();

        for (Language language : languageService.findAll()) {
            availableCodes.add(language.getCode());
        }

        List<Locale.LanguageRange> preferences =
                Locale.LanguageRange.parse(acceptLanguage);

        String languageCode = Locale.lookupTag(preferences, availableCodes);

        if (languageCode == null) {
            throw new IllegalArgumentException("Unsupported language");
        }

        return languageCode;
    }

    // Transforme les exceptions d'argument invalide en 400 Bad Request avec JSON {"error": message}.
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleInvalidRequest(
            IllegalArgumentException exception
    ) {
        LOGGER.warn("Variant request rejected: {}", exception.getMessage());
        return Map.of("code", exception instanceof DuplicateVariantSkuException ? "SKU_ALREADY_USED" : "VALIDATION_FAILED",
                "error", exception.getMessage());
    }

    @ExceptionHandler(VariantConflictException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> handleVersionConflict(VariantConflictException exception) {
        return Map.of("code", "VERSION_CONFLICT", "error", exception.getMessage());
    }

    // Transforme les violations d'intégrité de données en 400 Bad Request.
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleDataIntegrityViolation(
            DataIntegrityViolationException exception
    ) {
        LOGGER.warn("Variant request data integrity violation: {}", exception.getMessage());
        if (exception.getCause() instanceof ConstraintViolationException violation
                && "uk_variants_sku".equals(violation.getConstraintName())) {
            return Map.of("code", "SKU_ALREADY_USED", "error", "Variant SKU already exists");
        }
        return Map.of("code", "VALIDATION_FAILED", "error", "Variant data violates a constraint");
    }
}
