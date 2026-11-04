package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.CategoryTranslation;
import fr.flowershop.productservice.models.CategoryTranslationId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CategoryTranslationRepository extends JpaRepository<CategoryTranslation, CategoryTranslationId> {

    // Traductions appartenant à une catégorie.
    List<CategoryTranslation> findAllByIdCategoryId(UUID categoryId);

    // Traductions disponibles dans une langue.
    List<CategoryTranslation> findAllByIdLanguageId(UUID languageId);

    // Suppression des traductions avant celle de leur catégorie.
    void deleteAllByIdCategoryId(UUID categoryId);
}