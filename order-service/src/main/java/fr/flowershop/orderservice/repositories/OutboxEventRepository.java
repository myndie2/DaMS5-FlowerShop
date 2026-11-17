package fr.flowershop.orderservice.repositories;

import fr.flowershop.orderservice.models.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {
}

