package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.dto.ProductCategoriesUpdateRequest;
import fr.flowershop.productservice.dto.ProductCreatedResponse;
import fr.flowershop.productservice.dto.ProductRequest;
import fr.flowershop.productservice.dto.ProductResponse;
import fr.flowershop.productservice.dto.ProductTranslationRequest;
import fr.flowershop.productservice.dto.ProductVatUpdateRequest;
import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.services.LanguageService;
import fr.flowershop.productservice.services.ProductService;
import jakarta.validation.Valid;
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

    // Liste les produits actifs par défaut dans la langue demandée.
    @GetMapping
    public List<ProductResponse> findAll(
            @RequestHeader(name = "Accept-Language", defaultValue = "fr")
            String acceptLanguage,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        return productService.findAll(
                selectLanguage(acceptLanguage),
                includeInactive
        );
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
            @Valid @RequestBody ProductTranslationRequest request
    ) {
        return productService.updateTranslation(productId, request)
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
            @Valid @RequestBody ProductVatUpdateRequest request
    ) {
        if (!productService.updateVat(productId, request)) {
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
            @Valid @RequestBody ProductCategoriesUpdateRequest request
    ) {
        if (!productService.updateCategories(productId, request)) {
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
            @RequestParam boolean active
    ) {
        if (!productService.setActive(productId, active)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Product not found"
            );
        }
    }

    // Supprime logiquement le produit en conservant ses données.
    @DeleteMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID productId) {
        if (!productService.delete(productId)) {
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

    // Transforme les demandes refusées par le service en réponses HTTP 400.
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleInvalidRequest(
            IllegalArgumentException exception
    ) {
        return Map.of("error", exception.getMessage());
    }
}