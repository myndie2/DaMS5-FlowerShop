package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    // Recherche une catégorie non supprimée, active ou inactive.
    Optional<Category> findByCategoryIdAndDeletedAtIsNull(UUID categoryId);

    // Liste de gestion : catégories non supprimées, actives ou inactives.
    List<Category> findAllByDeletedAtIsNullOrderByCategoryIdAsc();

    // Liste boutique : catégories actives et non supprimées.
    List<Category> findAllByActiveTrueAndDeletedAtIsNullOrderByCategoryIdAsc();
}