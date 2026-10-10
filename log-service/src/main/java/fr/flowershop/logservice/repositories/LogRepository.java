package fr.flowershop.logservice.repositories;


import fr.flowershop.logservice.models.LogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface LogRepository extends JpaRepository<LogEntity, UUID> {
}
