package fr.flowershop.productservice.services;

import fr.flowershop.productservice.dto.CategoryRequest;
import fr.flowershop.productservice.dto.CategoryTranslationRequest;
import fr.flowershop.productservice.models.Category;
import fr.flowershop.productservice.models.CategoryTranslation;
import fr.flowershop.productservice.models.CategoryTranslationId;
import fr.flowershop.productservice.dto.CategoryCreatedResponse;
import fr.flowershop.productservice.dto.CategoryResponse;
import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.repositories.CategoryRepository;
import fr.flowershop.productservice.repositories.CategoryTranslationRepository;
import fr.flowershop.productservice.repositories.LanguageRepository;
import fr.flowershop.productservice.repositories.ProductCategoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;
import java.util.Optional;
import java.util.ArrayList;
import java.time.Instant;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final CategoryTranslationRepository translationRepository;
    private final LanguageRepository languageRepository;
    private final ProductCategoryRepository productCategoryRepository;

    public CategoryService(
            CategoryRepository categoryRepository,
            CategoryTranslationRepository translationRepository,
            LanguageRepository languageRepository,
            ProductCategoryRepository productCategoryRepository
    ) {
        this.categoryRepository = categoryRepository;
        this.translationRepository = translationRepository;
        this.languageRepository = languageRepository;
        this.productCategoryRepository = productCategoryRepository;
    }

    @PreAuthorize("hasRole('ADMIN')")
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

    @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Optional<CategoryResponse> findById(UUID categoryId, String languageCode, boolean includeInactive) {
        Optional<Category> result = categoryRepository.findByCategoryIdAndDeletedAtIsNull(categoryId);

        if (result.isEmpty()) {
            return Optional.empty();
        }

        Category category = result.get();

        // La boutique ne doit pas afficher une catégorie désactivée.
        if (!includeInactive && !category.isActive()) {
            return Optional.empty();
        }

        // Retrouve la langue demandée dans notre référentiel.
        Language language = languageRepository.findByCode(languageCode)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported language"
                ));

        CategoryTranslationId translationId = new CategoryTranslationId(
                categoryId,
                language.getLanguageId()
        );

        // Une traduction obligatoire absente constitue une anomalie.
        CategoryTranslation translation = translationRepository
                .findById(translationId)
                .orElseThrow(() -> new IllegalStateException(
                        "Required category translation is missing"
                ));

        return Optional.of(new CategoryResponse(
                category.getCategoryId(),
                category.isActive(),
                language.getLanguageId(),
                translation.getName()
        ));
    }

    @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<CategoryResponse> findAll(String languageCode, boolean includeInactive) {
        Language language = languageRepository.findByCode(languageCode)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported language"
                ));

        List<Category> categories;

        if (includeInactive) {
            categories = categoryRepository.findAllByDeletedAtIsNullOrderByCategoryIdAsc();
        } else {
            categories = categoryRepository.findAllByActiveTrueAndDeletedAtIsNullOrderByCategoryIdAsc();
        }

        // Charge les noms de la langue demandée.
        List<CategoryTranslation> translations =
                translationRepository.findAllByIdLanguageId(
                        language.getLanguageId()
                );

        Map<UUID, String> namesByCategory = new HashMap<>();

        for (CategoryTranslation translation : translations) {
            namesByCategory.put(
                    translation.getId().getCategoryId(),
                    translation.getName()
            );
        }

        List<CategoryResponse> responses = new ArrayList<>();

        for (Category category : categories) {
            String name = namesByCategory.get(category.getCategoryId());

            if (name == null) {
                throw new IllegalStateException(
                        "Required category translation is missing"
                );
            }

            responses.add(new CategoryResponse(
                    category.getCategoryId(),
                    category.isActive(),
                    language.getLanguageId(),
                    name
            ));
        }

        return responses;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Optional<CategoryResponse> updateTranslation(UUID categoryId, CategoryTranslationRequest request) {
        Optional<Category> result = categoryRepository.findByCategoryIdAndDeletedAtIsNull(categoryId);

        if (result.isEmpty()) {
            return Optional.empty();
        }

        Category category = result.get();

        // La langue indiquée doit exister dans le référentiel.
        if (!languageRepository.existsById(request.languageId())) {
            throw new IllegalArgumentException("Unknown language");
        }

        CategoryTranslationId id = new CategoryTranslationId(categoryId, request.languageId());

        // Chaque catégorie doit déjà posséder toutes ses traductions.
        CategoryTranslation translation = translationRepository.findById(id)
                .orElseThrow(() -> new IllegalStateException(
                        "Required category translation is missing"
                ));

        // Seul le nom dans cette langue est modifié.
        translation.setName(request.name());

        return Optional.of(new CategoryResponse(
                category.getCategoryId(),
                category.isActive(),
                request.languageId(),
                translation.getName()
        ));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean setActive(UUID categoryId, boolean active) {
        Optional<Category> result = categoryRepository.findByCategoryIdAndDeletedAtIsNull(categoryId);

        if (result.isEmpty()) {
            return false;
        }

        Category category = result.get();
        category.setActive(active);

        return true;
    }

    // Supprime logiquement la catégorie et détache les produits non supprimés.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean delete(UUID categoryId) {
        Optional<Category> result =
                categoryRepository.findByCategoryIdAndDeletedAtIsNull(categoryId);

        if (result.isEmpty()) {
            return false;
        }

        productCategoryRepository.deleteCategoryLinksForNonDeletedProducts(categoryId);

        Category category = result.get();

        category.setActive(false);
        category.setDeletedAt(Instant.now());

        // La catégorie et ses traductions restent en base.
        // JPA enregistre ces modifications à la validation de la transaction.
        return true;
    }
}