package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.ProductTranslation;
import fr.flowershop.productservice.models.ProductTranslationId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProductTranslationRepository
        extends JpaRepository<ProductTranslation, ProductTranslationId> {

    List<ProductTranslation> findAllByIdLanguageId(UUID languageId);

    List<ProductTranslation> findAllByIdLanguageIdAndIdProductIdIn(UUID languageId, List<UUID> productIds);
}