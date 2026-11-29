package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.Category;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    // Recherche une catégorie non supprimée, active ou inactive.
    Optional<Category> findByCategoryIdAndDeletedAtIsNull(UUID categoryId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Category c where c.categoryId = :id and c.deletedAt is null")
    Optional<Category> lockNonDeletedCategory(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Category c where c.categoryId in :ids order by c.categoryId")
    List<Category> lockCategories(@Param("ids") Collection<UUID> ids);

    // Liste de gestion : catégories non supprimées, actives ou inactives.
    List<Category> findAllByDeletedAtIsNullOrderByCategoryIdAsc();

    // Liste boutique : catégories actives et non supprimées.
    List<Category> findAllByActiveTrueAndDeletedAtIsNullOrderByCategoryIdAsc();
}
