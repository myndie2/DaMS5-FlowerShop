package fr.flowershop.logservice.services;

import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.repositories.LogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LogService {

    private final LogRepository logRepository;

    public LogService(LogRepository logRepository) {
        this.logRepository = logRepository;
    }

    @Transactional
    public LogEntity enregistrer(LogEntity log) {
        return logRepository.saveAndFlush(log);
    }
}
