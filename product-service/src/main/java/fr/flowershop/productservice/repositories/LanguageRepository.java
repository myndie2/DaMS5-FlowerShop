package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.Language;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface LanguageRepository extends JpaRepository<Language, UUID> {

    // Retourne les langues triées par code.
    List<Language> findAllByOrderByCodeAsc();

}