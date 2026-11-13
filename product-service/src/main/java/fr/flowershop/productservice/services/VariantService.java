package fr.flowershop.productservice.services;

import fr.flowershop.productservice.dto.VariantAttributeResponse;
import fr.flowershop.productservice.dto.VariantAttributeValueRequest;
import fr.flowershop.productservice.dto.VariantAttributesUpdateRequest;
import fr.flowershop.productservice.dto.VariantCreatedResponse;
import fr.flowershop.productservice.dto.VariantDetailResponse;
import fr.flowershop.productservice.dto.VariantRequest;
import fr.flowershop.productservice.dto.VariantResponse;
import fr.flowershop.productservice.models.Attribute;
import fr.flowershop.productservice.models.AttributeTranslation;
import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.models.Product;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.models.VariantAttribute;
import fr.flowershop.productservice.models.VariantAttributeId;
import fr.flowershop.productservice.repositories.AttributeRepository;
import fr.flowershop.productservice.repositories.AttributeTranslationRepository;
import fr.flowershop.productservice.repositories.LanguageRepository;
import fr.flowershop.productservice.repositories.ProductRepository;
import fr.flowershop.productservice.repositories.VariantAttributeRepository;
import fr.flowershop.productservice.repositories.VariantRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class VariantService {

    private final VariantRepository variantRepository;
    private final VariantAttributeRepository variantAttributeRepository;
    private final ProductRepository productRepository;
    private final AttributeRepository attributeRepository;
    private final AttributeTranslationRepository translationRepository;
    private final LanguageRepository languageRepository;

    public VariantService(
            VariantRepository variantRepository,
            VariantAttributeRepository variantAttributeRepository,
            ProductRepository productRepository,
            AttributeRepository attributeRepository,
            AttributeTranslationRepository translationRepository,
            LanguageRepository languageRepository
    ) {
        this.variantRepository = variantRepository;
        this.variantAttributeRepository = variantAttributeRepository;
        this.productRepository = productRepository;
        this.attributeRepository = attributeRepository;
        this.translationRepository = translationRepository;
        this.languageRepository = languageRepository;
    }

    // Crée une variante active par défaut pour un produit existant non supprimé.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Optional<VariantCreatedResponse> create(UUID productId, VariantRequest request) {
        Optional<Product> productOpt = productRepository.findByProductIdAndDeletedAtIsNull(productId);

        if (productOpt.isEmpty()) {
            return Optional.empty();
        }

        if (variantRepository.existsBySku(request.sku())) {
            throw new IllegalArgumentException("Variant SKU already exists");
        }

        Variant variant = new Variant(productId, request.sku());
        try {
            variantRepository.save(variant);
            variantRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new IllegalArgumentException("Variant SKU already exists");
        }

        return Optional.of(new VariantCreatedResponse(variant.getVariantId()));
    }

    // Consulte une variante par son identifiant unique.
    @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Optional<VariantResponse> findById(UUID variantId, boolean includeInactive) {
        Optional<Variant> result = variantRepository.findByVariantIdAndDeletedAtIsNull(variantId);

        if (result.isEmpty()) {
            return Optional.empty();
        }

        Variant variant = result.get();

        if (!includeInactive && !variant.isActive()) {
            return Optional.empty();
        }

        Optional<Product> productResult = productRepository.findByProductIdAndDeletedAtIsNull(variant.getProductId());

        if (productResult.isEmpty() || (!includeInactive && !productResult.get().isActive())) {
            return Optional.empty();
        }

        return Optional.of(new VariantResponse(
                variant.getVariantId(),
                variant.getProductId(),
                variant.getSku(),
                variant.isActive()
        ));
    }

    // Liste les variantes d'un produit.
    @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Optional<List<VariantResponse>> findAllByProductId(UUID productId, boolean includeInactive) {
        Optional<Product> productResult = productRepository.findByProductIdAndDeletedAtIsNull(productId);

        if (productResult.isEmpty() || (!includeInactive && !productResult.get().isActive())) {
            return Optional.empty();
        }

        List<Variant> variants;

        if (includeInactive) {
            variants = variantRepository.findAllByProductIdAndDeletedAtIsNullOrderBySkuAsc(productId);
        } else {
            variants = variantRepository.findAllByProductIdAndActiveTrueAndDeletedAtIsNullOrderBySkuAsc(productId);
        }

        List<VariantResponse> responses = variants.stream()
                .map(v -> new VariantResponse(v.getVariantId(), v.getProductId(), v.getSku(), v.isActive()))
                .toList();

        return Optional.of(responses);
    }

    // Modifie le SKU d'une variante.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean update(UUID variantId, VariantRequest request) {
        Optional<Variant> result = variantRepository.findByVariantIdAndDeletedAtIsNull(variantId);

        if (result.isEmpty()) {
            return false;
        }

        Variant variant = result.get();

        if (!hasNonDeletedParent(variant)) {
            return false;
        }

        if (!variant.getSku().equals(request.sku()) && variantRepository.existsBySku(request.sku())) {
            throw new IllegalArgumentException("Variant SKU already exists");
        }

        variant.setSku(request.sku());
        try {
            variantRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new IllegalArgumentException("Variant SKU already exists");
        }

        return true;
    }

    // Active ou désactive une variante.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean setActive(UUID variantId, boolean active) {
        Optional<Variant> result = variantRepository.findByVariantIdAndDeletedAtIsNull(variantId);

        if (result.isEmpty()) {
            return false;
        }

        Variant variant = result.get();

        if (!hasNonDeletedParent(variant)) {
            return false;
        }

        if (active) {
            validateAttributesForActivation(variantId);
        }

        variant.setActive(active);

        return true;
    }

    // Supprime logiquement une variante.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean delete(UUID variantId) {
        Optional<Variant> result = variantRepository.findByVariantIdAndDeletedAtIsNull(variantId);

        if (result.isEmpty()) {
            return false;
        }

        Variant variant = result.get();

        if (!hasNonDeletedParent(variant)) {
            return false;
        }

        variant.setActive(false);
        variant.setDeletedAt(Instant.now());

        return true;
    }

    // Associe ou remplace l'ensemble des caractéristiques d'une variante par mise à jour différentielle.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean updateAttributes(UUID variantId, VariantAttributesUpdateRequest request) {
        Optional<Variant> variantOpt = variantRepository.findByVariantIdAndDeletedAtIsNull(variantId);

        if (variantOpt.isEmpty()) {
            return false;
        }

        if (!hasNonDeletedParent(variantOpt.get())) {
            return false;
        }

        Set<UUID> seenAttributeIds = new HashSet<>();

        for (VariantAttributeValueRequest attrReq : request.attributes()) {
            if (!seenAttributeIds.add(attrReq.attributeId())) {
                throw new IllegalArgumentException("An attribute cannot appear more than once");
            }

            Attribute attribute = attributeRepository.findByAttributeIdAndDeletedAtIsNull(attrReq.attributeId())
                    .orElseThrow(() -> new IllegalArgumentException("Unknown or deleted attribute"));

            if (!attribute.isActive()) {
                throw new IllegalArgumentException("Attribute is inactive");
            }
        }

        // Chargement des associations actuelles pour calculer le différentiel.
        Map<UUID, VariantAttribute> existingMap = variantAttributeRepository.findAllByIdVariantId(variantId).stream()
                .collect(Collectors.toMap(va -> va.getId().getAttributeId(), Function.identity()));

        Set<UUID> targetAttributeIds = new HashSet<>();

        for (VariantAttributeValueRequest attrReq : request.attributes()) {
            UUID attrId = attrReq.attributeId();
            String trimmedValue = attrReq.value().trim();
            targetAttributeIds.add(attrId);

            VariantAttribute existing = existingMap.get(attrId);
            if (existing != null) {
                // Modification de la valeur si elle a changé.
                if (!existing.getValue().equals(trimmedValue)) {
                    existing.setValue(trimmedValue);
                }
            } else {
                // Nouvelle association.
                variantAttributeRepository.save(
                        new VariantAttribute(variantId, attrId, trimmedValue)
                );
            }
        }

        // Suppression des associations retirées de la requête.
        for (Map.Entry<UUID, VariantAttribute> entry : existingMap.entrySet()) {
            if (!targetAttributeIds.contains(entry.getKey())) {
                variantAttributeRepository.delete(entry.getValue());
            }
        }

        return true;
    }

    // Retire une caractéristique spécifique d'une variante.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean removeAttribute(UUID variantId, UUID attributeId) {
        Optional<Variant> variantOpt = variantRepository.findByVariantIdAndDeletedAtIsNull(variantId);

        if (variantOpt.isEmpty()) {
            return false;
        }

        if (!hasNonDeletedParent(variantOpt.get())) {
            return false;
        }

        VariantAttributeId id = new VariantAttributeId(variantId, attributeId);

        if (!variantAttributeRepository.existsById(id)) {
            return false;
        }

        variantAttributeRepository.deleteById(id);

        return true;
    }

    // Consulte les caractéristiques associées à une variante dans la langue demandée.
    @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Optional<List<VariantAttributeResponse>> findAttributesByVariantId(
            UUID variantId,
            String languageCode,
            boolean includeInactive
    ) {
        Optional<Variant> variantOpt = variantRepository.findByVariantIdAndDeletedAtIsNull(variantId);

        if (variantOpt.isEmpty()) {
            return Optional.empty();
        }

        Variant variant = variantOpt.get();

        if (!includeInactive && !variant.isActive()) {
            return Optional.empty();
        }

        Optional<Product> productResult = productRepository.findByProductIdAndDeletedAtIsNull(variant.getProductId());

        if (productResult.isEmpty() || (!includeInactive && !productResult.get().isActive())) {
            return Optional.empty();
        }

        Language language = languageRepository.findByCode(languageCode)
                .orElseThrow(() -> new IllegalArgumentException("Unsupported language"));

        List<VariantAttribute> associations = variantAttributeRepository.findAllByIdVariantId(variantId);

        if (associations.isEmpty()) {
            return Optional.of(List.of());
        }

        List<UUID> attributeIds = associations.stream()
                .map(a -> a.getId().getAttributeId())
                .toList();

        List<Attribute> attributes = attributeRepository.findAllById(attributeIds);
        Map<UUID, String> codesById = attributes.stream()
                .collect(Collectors.toMap(Attribute::getAttributeId, Attribute::getCode));

        List<AttributeTranslation> translations =
                translationRepository.findAllByIdLanguageIdAndIdAttributeIdIn(language.getLanguageId(), attributeIds);
        Map<UUID, String> namesById = translations.stream()
                .collect(Collectors.toMap(t -> t.getId().getAttributeId(), AttributeTranslation::getName));

        List<VariantAttributeResponse> responses = new ArrayList<>();

        for (VariantAttribute va : associations) {
            UUID attrId = va.getId().getAttributeId();
            String code = codesById.get(attrId);
            String name = namesById.get(attrId);

            if (code == null || name == null) {
                throw new IllegalStateException("Required attribute translation is missing");
            }

            responses.add(new VariantAttributeResponse(attrId, code, name, va.getValue()));
        }

        // Stabilise l'ordre des caractéristiques retournées par leur code.
        responses.sort(java.util.Comparator.comparing(VariantAttributeResponse::code));

        return Optional.of(responses);
    }

    // Consulte toutes les variantes d'un produit avec leurs caractéristiques sans requête N+1.
    @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Optional<List<VariantDetailResponse>> findAllWithAttributesByProductId(
            UUID productId,
            String languageCode,
            boolean includeInactive
    ) {
        Optional<Product> productResult = productRepository.findByProductIdAndDeletedAtIsNull(productId);

        if (productResult.isEmpty() || (!includeInactive && !productResult.get().isActive())) {
            return Optional.empty();
        }

        Language language = languageRepository.findByCode(languageCode)
                .orElseThrow(() -> new IllegalArgumentException("Unsupported language"));

        List<Variant> variants;

        if (includeInactive) {
            variants = variantRepository.findAllByProductIdAndDeletedAtIsNullOrderBySkuAsc(productId);
        } else {
            variants = variantRepository.findAllByProductIdAndActiveTrueAndDeletedAtIsNullOrderBySkuAsc(productId);
        }

        if (variants.isEmpty()) {
            return Optional.of(List.of());
        }

        List<UUID> variantIds = variants.stream().map(Variant::getVariantId).toList();
        List<VariantAttribute> allAssociations = variantAttributeRepository.findAllByIdVariantIdIn(variantIds);

        List<UUID> distinctAttributeIds = allAssociations.stream()
                .map(a -> a.getId().getAttributeId())
                .distinct()
                .toList();

        Map<UUID, String> codesById = new HashMap<>();
        Map<UUID, String> namesById = new HashMap<>();

        if (!distinctAttributeIds.isEmpty()) {
            List<Attribute> attributes =
                    attributeRepository.findAllById(distinctAttributeIds);
            for (Attribute a : attributes) {
                codesById.put(a.getAttributeId(), a.getCode());
            }

            List<AttributeTranslation> translations =
                    translationRepository.findAllByIdLanguageIdAndIdAttributeIdIn(
                            language.getLanguageId(),
                            distinctAttributeIds
                    );
            for (AttributeTranslation t : translations) {
                namesById.put(t.getId().getAttributeId(), t.getName());
            }
        }

        Map<UUID, List<VariantAttributeResponse>> attrsByVariant = new HashMap<>();

        for (VariantAttribute va : allAssociations) {
            UUID attrId = va.getId().getAttributeId();
            String code = codesById.get(attrId);
            String name = namesById.get(attrId);

            if (code == null || name == null) {
                throw new IllegalStateException("Required attribute translation is missing");
            }

            attrsByVariant.computeIfAbsent(va.getId().getVariantId(), k -> new ArrayList<>())
                    .add(new VariantAttributeResponse(attrId, code, name, va.getValue()));
        }

        List<VariantDetailResponse> detailResponses = new ArrayList<>();

        for (Variant v : variants) {
            List<VariantAttributeResponse> attrs =
                    attrsByVariant.getOrDefault(v.getVariantId(), new ArrayList<>());
            attrs.sort(java.util.Comparator.comparing(VariantAttributeResponse::code));
            detailResponses.add(new VariantDetailResponse(
                    v.getVariantId(),
                    v.getProductId(),
                    v.getSku(),
                    v.isActive(),
                    attrs
            ));
        }

        return Optional.of(detailResponses);
    }

    // Vérifie que le produit parent existe toujours et n'est pas supprimé logiquement.
    private boolean hasNonDeletedParent(Variant variant) {
        return productRepository.findByProductIdAndDeletedAtIsNull(variant.getProductId()).isPresent();
    }

    // Une variante réactivée ne doit référencer que des caractéristiques actives et non supprimées.
    private void validateAttributesForActivation(UUID variantId) {
        List<UUID> attributeIds = variantAttributeRepository.findAllByIdVariantId(variantId).stream()
                .map(association -> association.getId().getAttributeId())
                .distinct()
                .toList();

        if (attributeIds.isEmpty()) {
            return;
        }

        List<Attribute> attributes =
                attributeRepository.findAllByAttributeIdInAndDeletedAtIsNull(attributeIds);

        if (attributes.size() != attributeIds.size()) {
            throw new IllegalArgumentException(
                    "Cannot activate variant with unknown or deleted attributes"
            );
        }

        if (attributes.stream().anyMatch(attribute -> !attribute.isActive())) {
            throw new IllegalArgumentException(
                    "Cannot activate variant with inactive attributes"
            );
        }
    }
}
