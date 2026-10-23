package fr.flowershop.productservice.services;

import fr.flowershop.productservice.models.Language;
import fr.flowershop.productservice.repositories.LanguageRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class LanguageService {

    private final LanguageRepository languageRepository;

    public LanguageService(LanguageRepository languageRepository) {
        this.languageRepository = languageRepository;
    }

    @Transactional(readOnly = true)
    public List<Language> findAll() {
        return languageRepository.findAllByOrderByCodeAsc();
    }
}