package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.Language;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;
import java.util.Optional;

public interface LanguageRepository extends JpaRepository<Language, UUID> {

    // Retourne les langues triées par code.
    List<Language> findAllByOrderByCodeAsc();

    // Recherche une langue du référentiel à partir de son code.
    Optional<Language> findByCode(String code);

}