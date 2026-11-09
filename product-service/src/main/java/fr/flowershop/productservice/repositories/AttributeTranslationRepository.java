package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.AttributeTranslation;
import fr.flowershop.productservice.models.AttributeTranslationId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttributeTranslationRepository extends JpaRepository<AttributeTranslation, AttributeTranslationId> {

    // Traductions appartenant à une caractéristique.
    List<AttributeTranslation> findAllByIdAttributeId(UUID attributeId);

    // Traductions disponibles dans une langue.
    List<AttributeTranslation> findAllByIdLanguageId(UUID languageId);

    // Recherche d'une traduction spécifique par caractéristique et langue.
    Optional<AttributeTranslation> findByIdAttributeIdAndIdLanguageId(UUID attributeId, UUID languageId);

    // Traductions d'un ensemble de caractéristiques dans une langue donnée.
    List<AttributeTranslation> findAllByIdLanguageIdAndIdAttributeIdIn(UUID languageId, List<UUID> attributeIds);
}
