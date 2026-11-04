package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.dto.CategoryCreatedResponse;
import fr.flowershop.productservice.dto.CategoryRequest;
import fr.flowershop.productservice.dto.CategoryResponse;
import fr.flowershop.productservice.dto.CategoryTranslationRequest;
import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.services.CategoryService;
import fr.flowershop.productservice.services.LanguageService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@RestController
@RequestMapping("/categories")
public class CategoryController {

    private final CategoryService categoryService;
    private final LanguageService languageService;

    private static final Logger LOGGER = LoggerFactory.getLogger(CategoryController.class);

    public CategoryController(
            CategoryService categoryService,
            LanguageService languageService
    ) {
        this.categoryService = categoryService;
        this.languageService = languageService;
    }

    // Crée une catégorie avec toutes ses traductions et retourne son identifiant.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryCreatedResponse create(
            @Valid @RequestBody CategoryRequest request
    ) {
        try {
            CategoryCreatedResponse response = categoryService.create(request);
            LOGGER.info("Category created: categoryId={}", response.categoryId());
            return response;
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            LOGGER.error("Category creation failed: errorType={}", exception.getClass().getSimpleName());
            throw exception;
        }
    }

    // Liste les catégories dans la langue demandée, en masquant les inactives par défaut.
    @GetMapping
    public List<CategoryResponse> findAll(
            @RequestHeader(name = "Accept-Language", defaultValue = "fr")
            String acceptLanguage,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        String languageCode = selectLanguage(acceptLanguage);

        return categoryService.findAll(languageCode, includeInactive);
    }

    // Consulte une catégorie dans la langue demandée ; retourne 404 si elle est absente ou masquée.
    @GetMapping("/{categoryId}")
    public CategoryResponse findById(
            @PathVariable UUID categoryId,
            @RequestHeader(name = "Accept-Language", defaultValue = "fr")
            String acceptLanguage,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        String languageCode = selectLanguage(acceptLanguage);

        return categoryService.findById(
                categoryId, languageCode, includeInactive
        ).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Category not found"
        ));
    }

    // Corrige le nom dans une langue sans modifier les autres traductions.
    @PutMapping("/{categoryId}/translations")
    public CategoryResponse updateTranslation(
            @PathVariable UUID categoryId,
            @Valid @RequestBody CategoryTranslationRequest request
    ) {
        return categoryService.updateTranslation(categoryId, request)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Category not found"
                ));
    }

    // Active ou désactive une catégorie sans supprimer ses données.
    @PatchMapping("/{categoryId}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setActive(
            @PathVariable UUID categoryId,
            @RequestParam boolean active
    ) {
        boolean updated = categoryService.setActive(categoryId, active);

        if (!updated) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Category not found"
            );
        }
    }

    // Supprime une catégorie et ses traductions ; retourne 404 si elle n'existe pas.
    @DeleteMapping("/{categoryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID categoryId) {
        boolean deleted = categoryService.delete(categoryId);

        if (!deleted) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Category not found"
            );
        }
    }

    // Sélectionne une langue du référentiel selon les préférences de l'en-tête Accept-Language.
    private String selectLanguage(String acceptLanguage) {
        List<String> availableCodes = new ArrayList<>();

        for (Language language : languageService.findAll()) {
            availableCodes.add(language.getCode());
        }

        List<Locale.LanguageRange> preferences =
                Locale.LanguageRange.parse(acceptLanguage);

        String languageCode = Locale.lookupTag(preferences, availableCodes);

        // Aucune préférence ne correspond à une langue disponible.
        if (languageCode == null) {
            throw new IllegalArgumentException("Unsupported language");
        }

        return languageCode;
    }

    // Retourne 400 lorsqu'une demande est refusée ou que l'en-tête de langue est invalide.
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleInvalidRequest(
            IllegalArgumentException exception
    ) {
        LOGGER.warn("Category request rejected: invalid request");
        return Map.of("error", exception.getMessage());
    }
}