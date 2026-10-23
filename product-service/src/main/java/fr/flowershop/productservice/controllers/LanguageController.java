package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.services.LanguageService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/languages")
public class LanguageController {

    private final LanguageService languageService;

    public LanguageController(LanguageService languageService) {
        this.languageService = languageService;
    }

    // Retourne les langues disponibles.
    @GetMapping
    public List<Language> findAll() {
        return languageService.findAll();
    }
}