package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.exceptions.AttributeInUseException;
import fr.flowershop.productservice.dto.AttributeCreatedResponse;
import fr.flowershop.productservice.dto.AttributeRequest;
import fr.flowershop.productservice.dto.AttributeResponse;
import fr.flowershop.productservice.dto.AttributeTranslationRequest;
import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.services.AttributeService;
import fr.flowershop.productservice.services.LanguageService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
@RequestMapping("/attributes")
public class AttributeController {

    private static final Logger LOGGER = LoggerFactory.getLogger(AttributeController.class);

    private final AttributeService attributeService;
    private final LanguageService languageService;

    public AttributeController(
            AttributeService attributeService,
            LanguageService languageService
    ) {
        this.attributeService = attributeService;
        this.languageService = languageService;
    }

    // Crée une caractéristique avec toutes ses traductions et retourne son identifiant.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AttributeCreatedResponse create(
            @Valid @RequestBody AttributeRequest request
    ) {
        try {
            AttributeCreatedResponse response = attributeService.create(request);
            LOGGER.info("Attribute created: attributeId={}", response.attributeId());
            return response;
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            LOGGER.error("Attribute creation failed: errorType={}", exception.getClass().getSimpleName());
            throw exception;
        }
    }

    // Liste les caractéristiques dans la langue demandée, en masquant les inactives par défaut.
    @GetMapping
    public List<AttributeResponse> findAll(
            @RequestHeader(name = "Accept-Language", defaultValue = "fr")
            String acceptLanguage,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        String languageCode = selectLanguage(acceptLanguage);

        return attributeService.findAll(languageCode, includeInactive);
    }

    // Consulte une caractéristique dans la langue demandée ; retourne 404 si elle est absente ou masquée.
    @GetMapping("/{attributeId}")
    public AttributeResponse findById(
            @PathVariable UUID attributeId,
            @RequestHeader(name = "Accept-Language", defaultValue = "fr")
            String acceptLanguage,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        String languageCode = selectLanguage(acceptLanguage);

        return attributeService.findById(
                attributeId, languageCode, includeInactive
        ).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Attribute not found"
        ));
    }

    // Modifie une caractéristique (code et ensemble des traductions).
    @PutMapping("/{attributeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(
            @PathVariable UUID attributeId,
            @Valid @RequestBody AttributeRequest request
    ) {
        if (!attributeService.update(attributeId, request)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Attribute not found"
            );
        }
    }

    // Corrige le nom dans une langue sans modifier les autres traductions (PUT conventionnel).
    @PutMapping("/{attributeId}/translations")
    public AttributeResponse updateTranslation(
            @PathVariable UUID attributeId,
            @Valid @RequestBody AttributeTranslationRequest request
    ) {
        return attributeService.updateTranslation(attributeId, request)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Attribute not found"
                ));
    }

    // Corrige le nom dans une langue via PATCH pour supporter la variante de route.
    @PatchMapping("/{attributeId}/translations")
    public AttributeResponse patchTranslation(
            @PathVariable UUID attributeId,
            @Valid @RequestBody AttributeTranslationRequest request
    ) {
        return updateTranslation(attributeId, request);
    }

    // Active ou désactive une caractéristique sans supprimer ses données.
    @PatchMapping("/{attributeId}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setActive(
            @PathVariable UUID attributeId,
            @RequestParam boolean active
    ) {
        boolean updated = attributeService.setActive(attributeId, active);

        if (!updated) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Attribute not found"
            );
        }
    }

    // Supprime logiquement une caractéristique ; retourne 404 si elle n'existe pas.
    @DeleteMapping("/{attributeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID attributeId) {
        boolean deleted = attributeService.delete(attributeId);

        if (!deleted) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Attribute not found"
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
        LOGGER.warn("Attribute request rejected: invalid request");
        return Map.of("code", exception instanceof AttributeInUseException ? "ATTRIBUTE_IN_USE" : "VALIDATION_FAILED",
                "error", exception.getMessage());
    }
}
