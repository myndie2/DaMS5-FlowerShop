package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    // Toutes les catégories, pour leur gestion.
    List<Category> findAllByOrderByCategoryIdAsc();

    // Uniquement les catégories actives, pour la boutique.
    List<Category> findAllByActiveTrueOrderByCategoryIdAsc();
}