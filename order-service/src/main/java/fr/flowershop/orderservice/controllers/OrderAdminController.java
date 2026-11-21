package fr.flowershop.orderservice.controllers;

import fr.flowershop.orderservice.dto.*;
import fr.flowershop.orderservice.services.OrderConsultationService;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/admin/orders")
public class OrderAdminController {
    private final OrderConsultationService consultation;

    public OrderAdminController(OrderConsultationService consultation) { this.consultation = consultation; }

    @GetMapping
    public ResponseEntity<OrderPage> list(@RequestParam MultiValueMap<String, String> parameters) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(consultation.allOrders(OrderQuery.parse(parameters)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderDetailView> get(@PathVariable UUID id) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(consultation.anyOrder(id));
    }
}
