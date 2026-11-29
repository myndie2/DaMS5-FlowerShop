package fr.flowershop.productservice.services;

import fr.flowershop.productservice.dto.ProductCreatedResponse;
import fr.flowershop.productservice.exceptions.ProductVersionConflictException;
import fr.flowershop.productservice.dto.ProductRequest;
import fr.flowershop.productservice.dto.ProductTranslationRequest;
import fr.flowershop.productservice.dto.ProductResponse;
import fr.flowershop.productservice.dto.ProductCategoriesUpdateRequest;
import fr.flowershop.productservice.dto.ProductVatUpdateRequest;
import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.models.Product;
import fr.flowershop.productservice.models.ProductCategory;
import fr.flowershop.productservice.models.ProductCategoryId;
import fr.flowershop.productservice.models.ProductTranslation;
import fr.flowershop.productservice.models.ProductTranslationId;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.repositories.CategoryRepository;
import fr.flowershop.productservice.repositories.LanguageRepository;
import fr.flowershop.productservice.repositories.ProductCategoryRepository;
import fr.flowershop.productservice.repositories.ProductRepository;
import fr.flowershop.productservice.repositories.ProductTranslationRepository;
import fr.flowershop.productservice.repositories.VatRepository;
import fr.flowershop.productservice.repositories.VariantRepository;
import fr.flowershop.productservice.dto.ProductAttributeFilter;
import fr.flowershop.productservice.dto.ProductPageResponse;
import fr.flowershop.productservice.dto.ProductSearchCriteria;
import fr.flowershop.productservice.dto.ProductSort;
import fr.flowershop.productservice.repositories.ProductSpecifications;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.security.access.prepost.PreAuthorize;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.validation.annotation.Validated;
import fr.flowershop.productservice.dto.ProductSearchItemResponse;
import fr.flowershop.productservice.repositories.ProductPriceSummaryRepository;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayList;
import java.util.Optional;
import java.util.HashMap;
import java.util.Map;
import java.time.Instant;

@Service
@Validated
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductTranslationRepository translationRepository;
    private final ProductCategoryRepository productCategoryRepository;
    private final CategoryRepository categoryRepository;
    private final LanguageRepository languageRepository;
    private final VatRepository vatRepository;
    private final VariantRepository variantRepository;
    private final ProductPriceSummaryRepository priceSummaryRepository;

    public ProductService(
            ProductRepository productRepository,
            ProductTranslationRepository translationRepository,
            ProductCategoryRepository productCategoryRepository,
            CategoryRepository categoryRepository,
            LanguageRepository languageRepository,
            VatRepository vatRepository,
            VariantRepository variantRepository,
            ProductPriceSummaryRepository priceSummaryRepository
    ) {
        this.productRepository = productRepository;
        this.translationRepository = translationRepository;
        this.productCategoryRepository = productCategoryRepository;
        this.categoryRepository = categoryRepository;
        this.languageRepository = languageRepository;
        this.vatRepository = vatRepository;
        this.variantRepository = variantRepository;
        this.priceSummaryRepository = priceSummaryRepository;
    }

    // Crée un produit inactif avec ses traductions et ses catégories.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ProductCreatedResponse create(ProductRequest request) {
        if (!vatRepository.existsById(request.vatId())) {
            throw new IllegalArgumentException("Unknown VAT rate");
        }

        Set<UUID> categoryIds = lockCategories(request.categoryIds(), List.of());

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

        // Refuse plusieurs traductions pour une même langue.
        for (ProductTranslationRequest translation : request.translations()) {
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

        Product product = new Product(UUID.randomUUID(), request.vatId());
        productRepository.save(product);

        for (ProductTranslationRequest translation : request.translations()) {
            ProductTranslationId id = new ProductTranslationId(
                    product.getProductId(),
                    translation.languageId()
            );

            translationRepository.save(new ProductTranslation(
                    id,
                    translation.name(),
                    translation.description()
            ));
        }

        for (UUID categoryId : categoryIds) {
            ProductCategoryId id = new ProductCategoryId(
                    product.getProductId(),
                    categoryId
            );

            productCategoryRepository.save(new ProductCategory(id));
        }

        return new ProductCreatedResponse(product.getProductId());
    }

    // Retourne le produit dans la langue demandée, sans traduction de secours.
    @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<ProductResponse> findById(
            UUID productId,
            String languageCode,
            boolean includeInactive
    ) {
        Optional<Product> result =
                productRepository.findByProductIdAndDeletedAtIsNull(productId);

        if (result.isEmpty()) {
            return Optional.empty();
        }

        Product product = result.get();

        // Les produits inactifs sont masqués dans la consultation publique.
        if (!includeInactive && !product.isActive()) {
            return Optional.empty();
        }

        Language language = languageRepository.findByCode(languageCode)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported language"
                ));

        ProductTranslationId translationId = new ProductTranslationId(
                productId,
                language.getLanguageId()
        );

        ProductTranslation translation = translationRepository
                .findById(translationId)
                .orElseThrow(() -> new IllegalStateException(
                        "Required product translation is missing"
                ));

        List<UUID> categoryIds = new ArrayList<>();

        for (ProductCategory association :
                productCategoryRepository.findAllByIdProductId(productId)) {
            categoryIds.add(association.getId().getCategoryId());
        }

        // Stabilise l'ordre des identifiants renvoyés.
        categoryIds.sort(UUID::compareTo);

        return Optional.of(new ProductResponse(
                product.getProductId(),
                product.getVatId(),
                categoryIds,
                product.isActive(),
                language.getLanguageId(),
                translation.getName(),
                translation.getDescription(),
                includeInactive ? product.getVersion() : null
        ));
    }

    // Every mutation of an existing product locks its row before accessing related rows.
    // Keep this order for translations, categories, VAT, status and cascading soft deletion.
    // Modifie le nom et la description dans une seule langue.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Optional<ProductResponse> updateTranslation(UUID productId, ProductTranslationRequest request) {
        return updateTranslation(productId, request, null);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Optional<ProductResponse> updateTranslation(UUID productId, ProductTranslationRequest request, Long expectedVersion) {
        Optional<Product> result = lockProductAtVersion(productId, expectedVersion);
        if (result.isEmpty()) {
            return Optional.empty();
        }

        Language language = languageRepository.findById(request.languageId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown language"
                ));

        ProductTranslationId id = new ProductTranslationId(
                productId,
                request.languageId()
        );

        ProductTranslation translation = translationRepository.findById(id)
                .orElseThrow(() -> new IllegalStateException(
                        "Required product translation is missing"
                ));

        translation.setName(request.name());
        translation.setDescription(request.description());

        result.orElseThrow().advanceVersion();
        return findById(productId, language.getCode(), true);
    }

    // Modifie la TVA d'un produit non supprimé.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean updateVat(UUID productId, ProductVatUpdateRequest request) {
        return updateVat(productId, request, null);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean updateVat(UUID productId, ProductVatUpdateRequest request, Long expectedVersion) {
        Optional<Product> result =
                lockProductAtVersion(productId, expectedVersion);

        if (result.isEmpty()) {
            return false;
        }

        if (!vatRepository.existsById(request.vatId())) {
            throw new IllegalArgumentException("Unknown VAT rate");
        }

        result.get().setVatId(request.vatId());

        result.orElseThrow().advanceVersion();
        return true;
    }

    // Remplace les catégories
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean updateCategories(UUID productId, ProductCategoriesUpdateRequest request) {
        return updateCategories(productId, request, null);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean updateCategories(UUID productId, ProductCategoriesUpdateRequest request, Long expectedVersion) {
        Optional<Product> result = lockProductAtVersion(productId, expectedVersion);
        if (result.isEmpty()) {
            return false;
        }

        Set<UUID> categoryIds = lockCategories(request.categoryIds(),
                productCategoryRepository.findAllByIdProductId(productId));

        productCategoryRepository.deleteAllByIdProductId(productId);
        productCategoryRepository.flush();

        for (UUID categoryId : categoryIds) {
            ProductCategoryId id = new ProductCategoryId(
                    productId,
                    categoryId
            );

            productCategoryRepository.save(new ProductCategory(id));
        }

        result.orElseThrow().advanceVersion();
        return true;
    }

    // Produit existant, catégories par UUID, puis liens. Le retrait d'une catégorie ne verrouille aucun produit.
    private Set<UUID> lockCategories(List<UUID> requested, List<ProductCategory> previous) {
        Set<UUID> target = new HashSet<>(requested);
        if (target.size() != requested.size()) {
            throw new IllegalArgumentException("A category cannot appear more than once");
        }
        Set<UUID> affected = new HashSet<>(target);
        previous.forEach(link -> affected.add(link.getId().getCategoryId()));
        if (!affected.isEmpty()) {
            long valid = categoryRepository.lockCategories(affected).stream()
                    .filter(category -> category.getDeletedAt() == null && target.contains(category.getCategoryId()))
                    .count();
            if (valid != target.size()) {
                throw new IllegalArgumentException("Unknown or deleted category");
            }
        }
        return target;
    }

    // Retire le produit du catalogue en conservant ses données historiques.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean delete(UUID productId) {
        return delete(productId, null);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean delete(UUID productId, Long expectedVersion) {
        Optional<Product> result =
                lockProductAtVersion(productId, expectedVersion);

        if (result.isEmpty()) {
            return false;
        }

        Instant deletionTime = Instant.now();
        Product product = result.get();
        product.setActive(false);
        product.setDeletedAt(deletionTime);
        product.advanceVersion();

        // Supprime logiquement toutes ses variantes qui ne le sont pas encore.
        // Les variantes déjà supprimées conservent leur date de suppression existante.
        List<Variant> variants =
                variantRepository.findAllByProductIdAndDeletedAtIsNullOrderBySkuAsc(productId);
        for (Variant variant : variants) {
            variant.setActive(false);
            variant.setDeletedAt(deletionTime);
        }

        return true;
    }

    // Change l'état actif.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean setActive(UUID productId, boolean active) {
        return setActive(productId, active, null);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean setActive(UUID productId, boolean active, Long expectedVersion) {
        Optional<Product> result = lockProductAtVersion(productId, expectedVersion);

        if (result.isEmpty()) {
            return false;
        }

        result.get().setActive(active);

        result.orElseThrow().advanceVersion();
        return true;
    }

    private Optional<Product> lockProductAtVersion(UUID productId, Long expectedVersion) {
        Optional<Product> product = productRepository.lockNonDeletedProduct(productId);
        if (expectedVersion != null && product.isPresent() && product.get().getVersion() != expectedVersion) {
            throw new ProductVersionConflictException(productId);
        }
        return product;
    }

    // Recherche le catalogue public et prépare une réponse paginée.
    @Transactional(readOnly = true)
    public ProductPageResponse search(String languageCode, @NotNull @Valid ProductSearchCriteria criteria) {
        // JPA utilise un entier pour la position du premier résultat.
        long offset = (long) criteria.page() * criteria.size();

        if (offset > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Requested page is too large");
        }

        // Une caractéristique ne peut être demandée qu'une fois.
        Set<UUID> attributeIds = new HashSet<>();

        for (ProductAttributeFilter filter : criteria.attributes()) {
            if (!attributeIds.add(filter.attributeId())) {
                throw new IllegalArgumentException("An attribute cannot appear more than once");
            }
        }

        return searchPage(languageCode, criteria, false, null);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public ProductPageResponse searchAdministrative(
            String languageCode, @NotNull @Valid ProductSearchCriteria criteria, Boolean active
    ) {
        if ((long) criteria.page() * criteria.size() > Integer.MAX_VALUE
                || (criteria.sort() != ProductSort.NAME_ASC
                && criteria.sort() != ProductSort.NAME_DESC)) {
            throw new IllegalArgumentException("Invalid administrative search criteria");
        }
        return searchPage(languageCode, criteria, true, active);
    }

    private ProductPageResponse searchPage(
            String languageCode, ProductSearchCriteria criteria, boolean administrative, Boolean active
    ) {
        Language language = languageRepository.findByCode(languageCode)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported language"
                ));

        // Le tri est défini dans la spécification, la pagination reste en base.
        Page<Product> result = productRepository.findAll(
                administrative
                        ? ProductSpecifications.administrative(criteria, language.getLanguageId(), active)
                        : ProductSpecifications.matching(criteria, language.getLanguageId()),
                PageRequest.of(criteria.page(), criteria.size())
        );

        List<ProductSearchItemResponse> responses = new ArrayList<>();

        if (result.hasContent()) {
            List<UUID> productIds = new ArrayList<>();

            for (Product product : result.getContent()) {
                productIds.add(product.getProductId());
            }

            // Charge les prix minimums pour tous les produits de la page.
            Map<UUID, BigDecimal> prices = priceSummaryRepository.findMinimumPrices(productIds, criteria);

            // Charge uniquement les traductions de la page.
            Map<UUID, ProductTranslation> translations = new HashMap<>();

            for (ProductTranslation translation :
                    translationRepository
                            .findAllByIdLanguageIdAndIdProductIdIn(
                                    language.getLanguageId(),
                                    productIds
                            )) {
                translations.put(
                        translation.getId().getProductId(),
                        translation
                );
            }

            // Charge les associations de catégories pour toute la page.
            Map<UUID, List<UUID>> categories = new HashMap<>();

            for (ProductCategory association :
                    productCategoryRepository
                            .findAllByIdProductIdIn(productIds)) {
                categories.computeIfAbsent(
                        association.getId().getProductId(),
                        id -> new ArrayList<>()
                ).add(association.getId().getCategoryId());
            }

            for (Product product : result.getContent()) {
                ProductTranslation translation =
                        translations.get(product.getProductId());

                if (translation == null) {
                    throw new IllegalStateException("Required product translation is missing");
                }

                List<UUID> categoryIds = categories.getOrDefault(product.getProductId(), new ArrayList<>());
                categoryIds.sort(UUID::compareTo);

                responses.add(new ProductSearchItemResponse(
                        product.getProductId(),
                        product.getVatId(),
                        categoryIds,
                        product.isActive(),
                        language.getLanguageId(),
                        translation.getName(),
                        translation.getDescription(),
                        prices.get(product.getProductId()),
                        "EUR"
                ));
            }
        }

        return new ProductPageResponse(
                responses,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }
}
