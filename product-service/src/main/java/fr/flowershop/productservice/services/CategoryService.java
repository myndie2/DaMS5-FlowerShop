package fr.flowershop.productservice.services;

import fr.flowershop.productservice.dto.CategoryRequest;
import fr.flowershop.productservice.dto.CategoryResponse;
import fr.flowershop.productservice.dto.CategoryTranslationRequest;
import fr.flowershop.productservice.models.Category;
import fr.flowershop.productservice.models.CategoryTranslation;
import fr.flowershop.productservice.models.CategoryTranslationId;
import fr.flowershop.productservice.dto.CategoryCreatedResponse;
import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.repositories.CategoryRepository;
import fr.flowershop.productservice.repositories.CategoryTranslationRepository;
import fr.flowershop.productservice.repositories.LanguageRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final CategoryTranslationRepository translationRepository;
    private final LanguageRepository languageRepository;

    public CategoryService(
            CategoryRepository categoryRepository,
            CategoryTranslationRepository translationRepository,
            LanguageRepository languageRepository
    ) {
        this.categoryRepository = categoryRepository;
        this.translationRepository = translationRepository;
        this.languageRepository = languageRepository;
    }

    @Transactional
    public CategoryCreatedResponse create(CategoryRequest request) {
        List<Language> languages = languageRepository.findAllByOrderByCodeAsc();

        if (languages.isEmpty()) {
            throw new IllegalStateException("No languages configured");
        }

        Set<UUID> requiredLanguageIds = new HashSet<>();

        // Toutes les langues du référentiel sont obligatoires.
        for (Language language : languages) {
            requiredLanguageIds.add(language.getLanguageId());
        }

        Set<UUID> providedLanguageIds = new HashSet<>();

        // Vérifie qu'une langue n'est pas fournie plusieurs fois.
        for (CategoryTranslationRequest translation : request.translations()) {
            if (!providedLanguageIds.add(translation.languageId())) {
                throw new IllegalArgumentException(
                        "A language cannot appear more than once"
                );
            }
        }

        // Refuse les langues manquantes et les langues inconnues.
        if (!providedLanguageIds.equals(requiredLanguageIds)) {
            throw new IllegalArgumentException(
                    "Provide one translation for every available language"
            );
        }

        Category category = new Category(UUID.randomUUID());
        categoryRepository.save(category);

        for (CategoryTranslationRequest translation : request.translations()) {
            CategoryTranslationId id = new CategoryTranslationId(
                    category.getCategoryId(),
                    translation.languageId()
            );

            translationRepository.save(
                    new CategoryTranslation(id, translation.name())
            );
        }

        return new CategoryCreatedResponse(category.getCategoryId());
    }
}