package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.dto.LanguageResponse;
import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.services.LanguageService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/languages")
public class LanguageController {

    private final LanguageService languageService;

    public LanguageController(LanguageService languageService) {
        this.languageService = languageService;
    }

    @GetMapping
    public List<LanguageResponse> findAll() {
        List<LanguageResponse> responses = new ArrayList<>();
        for (Language language : languageService.findAll()) {
            responses.add(toResponse(language));
        }
        return responses;
    }

    // Convertit l'entité stockée en réponse destinée au client.
    private LanguageResponse toResponse(Language language) {
        return new LanguageResponse(
                language.getLanguageId(),
                language.getCode(),
                language.getName()
        );
    }
}