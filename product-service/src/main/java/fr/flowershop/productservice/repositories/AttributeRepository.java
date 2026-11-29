package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.Attribute;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttributeRepository extends JpaRepository<Attribute, UUID> {

    // Recherche une caractéristique non supprimée, active ou inactive.
    Optional<Attribute> findByAttributeIdAndDeletedAtIsNull(UUID attributeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Attribute a where a.attributeId = :attributeId and a.deletedAt is null")
    Optional<Attribute> lockNonDeletedAttribute(@Param("attributeId") UUID attributeId);

    // PostgreSQL acquiert les verrous dans l'ordre des UUID, quel que soit l'ordre de la requête HTTP.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select a from Attribute a
            where a.attributeId in :attributeIds and a.deletedAt is null
            order by a.attributeId
            """)
    List<Attribute> lockNonDeletedAttributes(@Param("attributeIds") List<UUID> attributeIds);

    // Recherche une caractéristique par son code unique.
    Optional<Attribute> findByCode(String code);

    // Vérifie si un code est déjà utilisé dans la table attributes.
    boolean existsByCode(String code);

    // Liste de gestion : caractéristiques non supprimées, actives ou inactives, triées par code.
    List<Attribute> findAllByDeletedAtIsNullOrderByCodeAsc();

    // Liste boutique : caractéristiques actives et non supprimées, triées par code.
    List<Attribute> findAllByActiveTrueAndDeletedAtIsNullOrderByCodeAsc();
}
