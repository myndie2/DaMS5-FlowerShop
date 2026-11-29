package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.dto.ProductCategoriesUpdateRequest;
import fr.flowershop.productservice.dto.ProductCreatedResponse;
import fr.flowershop.productservice.exceptions.ProductVersionConflictException;
import jakarta.validation.constraints.PositiveOrZero;
import fr.flowershop.productservice.dto.ProductRequest;
import fr.flowershop.productservice.dto.ProductResponse;
import fr.flowershop.productservice.dto.ProductTranslationRequest;
import fr.flowershop.productservice.dto.ProductVatUpdateRequest;
import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.services.LanguageService;
import fr.flowershop.productservice.services.ProductService;
import fr.flowershop.productservice.dto.ProductAttributeFilter;
import fr.flowershop.productservice.dto.ProductPageResponse;
import fr.flowershop.productservice.dto.ProductSearchCriteria;
import fr.flowershop.productservice.dto.ProductSort;
import jakarta.validation.Valid;
import jakarta.validation.ConstraintViolationException;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.math.BigDecimal;

@RestController
@RequestMapping("/products")
public class ProductController {

    private final ProductService productService;
    private final LanguageService languageService;

    public ProductController(
            ProductService productService,
            LanguageService languageService
    ) {
        this.productService = productService;
        this.languageService = languageService;
    }

    // Crée un produit inactif et retourne son identifiant.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductCreatedResponse create(
            @Valid @RequestBody ProductRequest request
    ) {
        return productService.create(request);
    }

    // Consulte uniquement les produits publics, avec filtres et pagination.
    @GetMapping
    public ProductPageResponse search(
            @RequestHeader(name = "Accept-Language", defaultValue = "fr")
            String acceptLanguage,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) String sku,
            @RequestParam(name = "attribute", required = false)
            List<String> attributes,
            @RequestParam(defaultValue = "NAME_ASC") ProductSort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(defaultValue = "false") boolean inStock
    ) {
        ProductSearchCriteria criteria = new ProductSearchCriteria(
                search,
                categoryId,
                sku,
                parseAttributes(attributes),
                sort,
                page,
                size,
                minPrice,
                maxPrice,
                inStock
        );

        return productService.search(
                selectLanguage(acceptLanguage),
                criteria
        );
    }

    // Convertit les paramètres HTTP en caractéristiques structurées.
    private List<ProductAttributeFilter> parseAttributes(List<String> values) {
        if (values == null) {
            return List.of();
        }

        if (values.size() > 10) {
            throw new IllegalArgumentException("At most 10 attribute filters are allowed");
        }

        List<ProductAttributeFilter> filters = new ArrayList<>();

        for (String value : values) {
            String[] parts = value.split(":", 2);

            if (parts.length != 2) {
                throw new IllegalArgumentException("Attribute filter must use attributeId:value");
            }

            UUID attributeId;

            try {
                attributeId = UUID.fromString(parts[0]);

                if (!attributeId.toString().equalsIgnoreCase(parts[0])) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("Invalid attribute identifier");
            }

            filters.add(new ProductAttributeFilter(
                    attributeId,
                    parts[1].strip()
            ));
        }

        return List.copyOf(filters);
    }

    // Les critères refusés par la validation du service retournent HTTP 400.
    @ExceptionHandler(ConstraintViolationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleInvalidSearchCriteria(ConstraintViolationException exception) {
        return Map.of("error", "Invalid search criteria");
    }

    // Retourne le détail d'un produit non supprimé.
    @GetMapping("/{productId}")
    public ProductResponse findById(
            @PathVariable UUID productId,
            @RequestHeader(name = "Accept-Language", defaultValue = "fr")
            String acceptLanguage,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        return productService.findById(
                productId,
                selectLanguage(acceptLanguage),
                includeInactive
        ).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Product not found"
        ));
    }

    // Remplace le nom et la description dans une seule langue.
    @PutMapping("/{productId}/translations")
    public ProductResponse updateTranslation(
            @PathVariable UUID productId,
            @Valid @RequestBody ProductTranslationRequest request,
            @RequestParam(required = false) @PositiveOrZero Long expectedVersion
    ) {
        return productService.updateTranslation(productId, request, expectedVersion)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Product not found"
                ));
    }

    // Remplace la TVA du produit.
    @PutMapping("/{productId}/vat")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateVat(
            @PathVariable UUID productId,
            @Valid @RequestBody ProductVatUpdateRequest request,
            @RequestParam(required = false) @PositiveOrZero Long expectedVersion
    ) {
        if (!productService.updateVat(productId, request, expectedVersion)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Product not found"
            );
        }
    }

    // Remplace les catégories ; une liste vide retire toutes les associations courantes.
    @PutMapping("/{productId}/categories")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateCategories(
            @PathVariable UUID productId,
            @Valid @RequestBody ProductCategoriesUpdateRequest request,
            @RequestParam(required = false) @PositiveOrZero Long expectedVersion
    ) {
        if (!productService.updateCategories(productId, request, expectedVersion)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Product not found"
            );
        }
    }

    // Active ou désactive un produit non supprimé.
    @PatchMapping("/{productId}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setActive(
            @PathVariable UUID productId,
            @RequestParam boolean active,
            @RequestParam(required = false) @PositiveOrZero Long expectedVersion
    ) {
        if (!productService.setActive(productId, active, expectedVersion)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Product not found"
            );
        }
    }

    // Supprime logiquement le produit en conservant ses données.
    @DeleteMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID productId,
            @RequestParam(required = false) @PositiveOrZero Long expectedVersion) {
        if (!productService.delete(productId, expectedVersion)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Product not found"
            );
        }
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

    @ExceptionHandler(ProductVersionConflictException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> handleVersionConflict(ProductVersionConflictException exception) {
        return Map.of("code", "VERSION_CONFLICT", "error", exception.getMessage());
    }

    // Transforme les demandes refusées par le service en réponses HTTP 400.
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleInvalidRequest(
            IllegalArgumentException exception
    ) {
        return Map.of("error", exception.getMessage());
    }
}