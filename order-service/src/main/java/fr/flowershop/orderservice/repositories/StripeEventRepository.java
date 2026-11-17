package fr.flowershop.orderservice.repositories;

import fr.flowershop.orderservice.models.StripeEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StripeEventRepository extends JpaRepository<StripeEvent, String> {
}

