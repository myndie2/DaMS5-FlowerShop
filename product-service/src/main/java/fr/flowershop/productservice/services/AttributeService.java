package fr.flowershop.productservice.services;

import fr.flowershop.productservice.exceptions.AttributeInUseException;
import fr.flowershop.productservice.dto.AttributeCreatedResponse;
import fr.flowershop.productservice.dto.AttributeRequest;
import fr.flowershop.productservice.dto.AttributeResponse;
import fr.flowershop.productservice.dto.AttributeTranslationRequest;
import fr.flowershop.productservice.models.Attribute;
import fr.flowershop.productservice.models.AttributeTranslation;
import fr.flowershop.productservice.models.AttributeTranslationId;
import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.repositories.AttributeRepository;
import fr.flowershop.productservice.repositories.AttributeTranslationRepository;
import fr.flowershop.productservice.repositories.LanguageRepository;
import fr.flowershop.productservice.repositories.VariantAttributeRepository;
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

@Service
public class AttributeService {

    private final AttributeRepository attributeRepository;
    private final AttributeTranslationRepository translationRepository;
    private final LanguageRepository languageRepository;
    private final VariantAttributeRepository variantAttributeRepository;

    public AttributeService(
            AttributeRepository attributeRepository,
            AttributeTranslationRepository translationRepository,
            LanguageRepository languageRepository,
            VariantAttributeRepository variantAttributeRepository
    ) {
        this.attributeRepository = attributeRepository;
        this.translationRepository = translationRepository;
        this.languageRepository = languageRepository;
        this.variantAttributeRepository = variantAttributeRepository;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public AttributeCreatedResponse create(AttributeRequest request) {
        if (attributeRepository.existsByCode(request.code())) {
            throw new IllegalArgumentException("Attribute code already exists");
        }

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
        for (AttributeTranslationRequest translation : request.translations()) {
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

        Attribute attribute = new Attribute(request.code());
        attributeRepository.save(attribute);

        for (AttributeTranslationRequest translation : request.translations()) {
            AttributeTranslationId id = new AttributeTranslationId(
                    attribute.getAttributeId(),
                    translation.languageId()
            );

            translationRepository.save(
                    new AttributeTranslation(id, translation.name())
            );
        }

        return new AttributeCreatedResponse(attribute.getAttributeId());
    }

    @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Optional<AttributeResponse> findById(UUID attributeId, String languageCode, boolean includeInactive) {
        Optional<Attribute> result = attributeRepository.findByAttributeIdAndDeletedAtIsNull(attributeId);

        if (result.isEmpty()) {
            return Optional.empty();
        }

        Attribute attribute = result.get();

        // La boutique ne doit pas afficher une caractéristique désactivée.
        if (!includeInactive && !attribute.isActive()) {
            return Optional.empty();
        }

        // Retrouve la langue demandée dans notre référentiel.
        Language language = languageRepository.findByCode(languageCode)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported language"
                ));

        AttributeTranslationId translationId = new AttributeTranslationId(
                attributeId,
                language.getLanguageId()
        );

        // Une traduction obligatoire absente constitue une anomalie.
        AttributeTranslation translation = translationRepository
                .findById(translationId)
                .orElseThrow(() -> new IllegalStateException(
                        "Required attribute translation is missing"
                ));

        return Optional.of(new AttributeResponse(
                attribute.getAttributeId(),
                attribute.getCode(),
                attribute.isActive(),
                language.getLanguageId(),
                translation.getName()
        ));
    }

    @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<AttributeResponse> findAll(String languageCode, boolean includeInactive) {
        Language language = languageRepository.findByCode(languageCode)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported language"
                ));

        List<Attribute> attributes;

        if (includeInactive) {
            attributes = attributeRepository.findAllByDeletedAtIsNullOrderByCodeAsc();
        } else {
            attributes = attributeRepository.findAllByActiveTrueAndDeletedAtIsNullOrderByCodeAsc();
        }

        // Charge les noms de la langue demandée.
        List<AttributeTranslation> translations =
                translationRepository.findAllByIdLanguageId(
                        language.getLanguageId()
                );

        Map<UUID, String> namesByAttribute = new HashMap<>();

        for (AttributeTranslation translation : translations) {
            namesByAttribute.put(
                    translation.getId().getAttributeId(),
                    translation.getName()
            );
        }

        List<AttributeResponse> responses = new ArrayList<>();

        for (Attribute attribute : attributes) {
            String name = namesByAttribute.get(attribute.getAttributeId());

            if (name == null) {
                throw new IllegalStateException(
                        "Required attribute translation is missing"
                );
            }

            responses.add(new AttributeResponse(
                    attribute.getAttributeId(),
                    attribute.getCode(),
                    attribute.isActive(),
                    language.getLanguageId(),
                    name
            ));
        }

        return responses;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Optional<AttributeResponse> updateTranslation(UUID attributeId, AttributeTranslationRequest request) {
        Optional<Attribute> result = attributeRepository.findByAttributeIdAndDeletedAtIsNull(attributeId);

        if (result.isEmpty()) {
            return Optional.empty();
        }

        Attribute attribute = result.get();

        // La langue indiquée doit exister dans le référentiel.
        if (!languageRepository.existsById(request.languageId())) {
            throw new IllegalArgumentException("Unknown language");
        }

        AttributeTranslationId id = new AttributeTranslationId(attributeId, request.languageId());

        // Chaque caractéristique doit déjà posséder toutes ses traductions.
        AttributeTranslation translation = translationRepository.findById(id)
                .orElseThrow(() -> new IllegalStateException(
                        "Required attribute translation is missing"
                ));

        // Seul le nom dans cette langue est modifié.
        translation.setName(request.name());

        return Optional.of(new AttributeResponse(
                attribute.getAttributeId(),
                attribute.getCode(),
                attribute.isActive(),
                request.languageId(),
                translation.getName()
        ));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean update(UUID attributeId, AttributeRequest request) {
        Optional<Attribute> result = attributeRepository.lockNonDeletedAttribute(attributeId);

        if (result.isEmpty()) {
            return false;
        }

        Attribute attribute = result.get();

        // Si le code change, vérifie qu'il n'est pas déjà utilisé par une autre caractéristique.
        if (!attribute.getCode().equals(request.code()) && attributeRepository.existsByCode(request.code())) {
            throw new IllegalArgumentException("Attribute code already exists");
        }

        List<Language> languages = languageRepository.findAllByOrderByCodeAsc();

        if (languages.isEmpty()) {
            throw new IllegalStateException("No languages configured");
        }

        Set<UUID> requiredLanguageIds = new HashSet<>();

        for (Language language : languages) {
            requiredLanguageIds.add(language.getLanguageId());
        }

        Set<UUID> providedLanguageIds = new HashSet<>();

        for (AttributeTranslationRequest translation : request.translations()) {
            if (!providedLanguageIds.add(translation.languageId())) {
                throw new IllegalArgumentException(
                        "A language cannot appear more than once"
                );
            }
        }

        if (!providedLanguageIds.equals(requiredLanguageIds)) {
            throw new IllegalArgumentException(
                    "Provide one translation for every available language"
            );
        }

        attribute.setCode(request.code());

        for (AttributeTranslationRequest translation : request.translations()) {
            AttributeTranslationId id = new AttributeTranslationId(
                    attributeId,
                    translation.languageId()
            );

            AttributeTranslation existing = translationRepository.findById(id).orElse(null);

            if (existing != null) {
                existing.setName(translation.name());
            } else {
                translationRepository.save(
                        new AttributeTranslation(id, translation.name())
                );
            }
        }

        return true;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean setActive(UUID attributeId, boolean active) {
        Optional<Attribute> result = attributeRepository.lockNonDeletedAttribute(attributeId);

        if (result.isEmpty()) {
            return false;
        }

        if (!active && variantAttributeRepository.existsByAttributeIdAndVariantActiveTrue(attributeId)) {
            throw new AttributeInUseException("Cannot deactivate attribute used by active variants");
        }

        Attribute attribute = result.get();
        attribute.setActive(active);

        return true;
    }

    // Retire la caractéristique du catalogue sans effacer ses données.
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public boolean delete(UUID attributeId) {
        Optional<Attribute> result = attributeRepository.lockNonDeletedAttribute(attributeId);

        if (result.isEmpty()) {
            return false;
        }

        if (variantAttributeRepository.existsByAttributeIdAndVariantActiveTrue(attributeId)) {
            throw new AttributeInUseException("Cannot delete attribute used by active variants");
        }

        Attribute attribute = result.get();

        attribute.setActive(false);
        attribute.setDeletedAt(Instant.now());

        // La caractéristique et ses traductions restent en base.
        // JPA enregistre ces modifications à la validation de la transaction.
        return true;
    }
}
