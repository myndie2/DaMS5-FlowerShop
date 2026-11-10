package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.Attribute;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttributeRepository extends JpaRepository<Attribute, UUID> {

    // Recherche une caractéristique non supprimée, active ou inactive.
    Optional<Attribute> findByAttributeIdAndDeletedAtIsNull(UUID attributeId);

    // Recherche une caractéristique par son code unique.
    Optional<Attribute> findByCode(String code);

    // Vérifie si un code est déjà utilisé dans la table attributes.
    boolean existsByCode(String code);

    // Liste de gestion : caractéristiques non supprimées, actives ou inactives, triées par code.
    List<Attribute> findAllByDeletedAtIsNullOrderByCodeAsc();

    // Liste boutique : caractéristiques actives et non supprimées, triées par code.
    List<Attribute> findAllByActiveTrueAndDeletedAtIsNullOrderByCodeAsc();

    // Recherche un ensemble de caractéristiques par leurs identifiants.
    List<Attribute> findAllByAttributeIdInAndDeletedAtIsNull(List<UUID> attributeIds);
}
