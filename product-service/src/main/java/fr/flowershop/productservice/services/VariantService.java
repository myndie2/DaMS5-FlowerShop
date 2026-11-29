package fr.flowershop.productservice.services;

import fr.flowershop.productservice.exceptions.DuplicateVariantSkuException;
import fr.flowershop.productservice.dto.VariantAttributeResponse;
import fr.flowershop.productservice.dto.VariantAttributeValueRequest;
import fr.flowershop.productservice.dto.VariantAttributesUpdateRequest;
import fr.flowershop.productservice.dto.VariantCreatedResponse;
import fr.flowershop.productservice.dto.VariantCreateRequest;
import fr.flowershop.productservice.dto.VariantDetailResponse;
import fr.flowershop.productservice.dto.VariantRequest;
import fr.flowershop.productservice.dto.VariantResponse;
import fr.flowershop.productservice.dto.VariantUpdateRequest;
import fr.flowershop.productservice.exceptions.VariantConflictException;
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
import org.springframework.transaction.annotation.Isolation;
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

    // Crée une variante inactive pour un produit existant non supprimé.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Optional<VariantCreatedResponse> create(UUID productId, VariantRequest request) {
        return create(productId, new VariantCreateRequest(request.sku(), List.of()));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Optional<VariantCreatedResponse> create(UUID productId, VariantCreateRequest request) {
        Optional<Product> productOpt = productRepository.lockNonDeletedProduct(productId);

        if (productOpt.isEmpty()) {
            return Optional.empty();
        }

        if (variantRepository.existsBySku(request.sku())) {
            throw new DuplicateVariantSkuException();
        }

        Variant variant = new Variant(productId, request.sku());
        variant.setActive(false);
        try {
            variantRepository.save(variant);
            variantRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new DuplicateVariantSkuException();
        }

        validateAndLockAttributes(request.attributes());
        for (VariantAttributeValueRequest attribute : request.attributes()) {
            variantAttributeRepository.save(new VariantAttribute(
                    variant.getVariantId(), attribute.attributeId(), attribute.value().trim()));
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
                variant.isActive(),
                includeInactive ? variant.getVersion() : null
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
                .map(v -> new VariantResponse(v.getVariantId(), v.getProductId(), v.getSku(), v.isActive(),
                        includeInactive ? v.getVersion() : null))
                .toList();

        return Optional.of(responses);
    }

    // Modifie atomiquement le SKU et les attributs fournis.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean update(UUID variantId, VariantUpdateRequest request) {
        return updateVariant(variantId, request.sku(), request.attributes(), request.expectedVersion());
    }

    private boolean updateVariant(UUID variantId, String sku, List<VariantAttributeValueRequest> attributes,
                                  long expectedVersion) {
        Optional<Variant> result = lockVariantForMutation(variantId);

        if (result.isEmpty()) {
            return false;
        }

        Variant variant = result.get();

        verifyVersion(variant, expectedVersion);
        if (sku != null && !variant.getSku().equals(sku)) {
            if (variantRepository.existsBySku(sku)) {
                throw new DuplicateVariantSkuException();
            }
            variant.setSku(sku);
        }
        if (attributes != null) {
            replaceAttributes(variantId, attributes);
        }
        variant.advanceVersion();
        variantRepository.flush();
        return true;
    }

    // Active ou désactive une variante.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean setActive(UUID variantId, boolean active, long expectedVersion) {
        Optional<Variant> result = lockVariantForMutation(variantId);

        if (result.isEmpty()) {
            return false;
        }

        Variant variant = result.get();
        verifyVersion(variant, expectedVersion);

        if (active) {
            validateAttributesForActivation(variantId);
        }

        if (variant.isActive() != active) {
            variant.setActive(active);
            variant.advanceVersion();
        }

        return true;
    }

    // Supprime logiquement une variante.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean delete(UUID variantId, long expectedVersion) {
        Optional<Variant> result = lockVariantForMutation(variantId);

        if (result.isEmpty()) {
            return false;
        }

        Variant variant = result.get();
        verifyVersion(variant, expectedVersion);

        variant.setActive(false);
        variant.setDeletedAt(Instant.now());
        variant.advanceVersion();

        return true;
    }

    // Associe ou remplace l'ensemble des caractéristiques d'une variante par mise à jour différentielle.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean updateAttributes(UUID variantId, VariantAttributesUpdateRequest request) {
        return updateVariant(variantId, null, request.attributes(), request.expectedVersion());
    }

    private void replaceAttributes(UUID variantId, List<VariantAttributeValueRequest> requested) {
        Set<UUID> targetAttributeIds = validateAndLockAttributes(requested);
        // Chargement des associations actuelles pour calculer le différentiel.
        Map<UUID, VariantAttribute> existingMap = variantAttributeRepository.findAllByIdVariantId(variantId).stream()
                .collect(Collectors.toMap(va -> va.getId().getAttributeId(), Function.identity()));

        for (VariantAttributeValueRequest attrReq : requested) {
            UUID attrId = attrReq.attributeId();
            String trimmedValue = attrReq.value().trim();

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

    }

    // Retire une caractéristique spécifique d'une variante.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean removeAttribute(UUID variantId, UUID attributeId) {
        Optional<Variant> variant = lockVariantForMutation(variantId);
        if (variant.isEmpty()) {
            return false;
        }

        VariantAttributeId id = new VariantAttributeId(variantId, attributeId);

        if (!variantAttributeRepository.existsById(id)) {
            return false;
        }

        variantAttributeRepository.deleteById(id);
        variant.get().advanceVersion();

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
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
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
                    attrs,
                    includeInactive ? v.getVersion() : null
            ));
        }

        return Optional.of(detailResponses);
    }

    // Verrouille le produit avant la variante. La projection ne charge pas d'entité avant l'attente.
    private Optional<Variant> lockVariantForMutation(UUID variantId) {
        Optional<UUID> productId = variantRepository.findProductIdOfNonDeletedVariant(variantId);
        if (productId.isEmpty() || productRepository.lockNonDeletedProduct(productId.get()).isEmpty()) {
            return Optional.empty();
        }
        return variantRepository.lockNonDeletedVariant(variantId)
                .filter(variant -> variant.getProductId().equals(productId.get()));
    }

    private void verifyVersion(Variant variant, long expectedVersion) {
        if (variant.getVersion() != expectedVersion) {
            throw new VariantConflictException(variant.getVariantId(), expectedVersion);
        }
    }

    // Une variante réactivée ne doit référencer que des caractéristiques actives et non supprimées.
    private void validateAttributesForActivation(UUID variantId) {
        List<UUID> attributeIds = variantAttributeRepository.findAllByIdVariantId(variantId).stream()
                .map(association -> association.getId().getAttributeId())
                .distinct()
                .toList();

        List<Attribute> attributes = lockAttributes(attributeIds);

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

    // Produit, variante, puis attributs : conserver les verrous jusqu'à l'écriture des associations.
    private Set<UUID> validateAndLockAttributes(List<VariantAttributeValueRequest> requested) {
        List<UUID> attributeIds = requested.stream().map(VariantAttributeValueRequest::attributeId).distinct().toList();
        Map<UUID, Attribute> lockedAttributes = lockAttributes(attributeIds).stream()
                .collect(Collectors.toMap(Attribute::getAttributeId, Function.identity()));
        Set<UUID> targetAttributeIds = new HashSet<>();
        for (VariantAttributeValueRequest entry : requested) {
            if (!targetAttributeIds.add(entry.attributeId())) {
                throw new IllegalArgumentException("An attribute cannot appear more than once");
            }
            Attribute attribute = lockedAttributes.get(entry.attributeId());
            if (attribute == null) {
                throw new IllegalArgumentException("Unknown or deleted attribute");
            }
            if (!attribute.isActive()) {
                throw new IllegalArgumentException("Attribute is inactive");
            }
        }
        return targetAttributeIds;
    }

    private List<Attribute> lockAttributes(List<UUID> attributeIds) {
        return attributeIds.isEmpty() ? List.of() : attributeRepository.lockNonDeletedAttributes(attributeIds);
    }
}
