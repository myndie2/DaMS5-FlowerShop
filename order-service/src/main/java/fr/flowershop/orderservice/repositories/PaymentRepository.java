package fr.flowershop.orderservice.repositories;

import fr.flowershop.orderservice.models.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
}

