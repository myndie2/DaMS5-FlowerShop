package fr.flowershop.orderservice.controllers;

import fr.flowershop.orderservice.dto.CreateOrderRequest;
import fr.flowershop.orderservice.dto.OrderView;
import fr.flowershop.orderservice.ports.CheckoutSources.Caller;
import fr.flowershop.orderservice.services.OrderCreationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/orders")
public class OrderController {
    private final OrderCreationService service;

    public OrderController(OrderCreationService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<OrderView> create(@Valid @RequestBody CreateOrderRequest request,
                                            @RequestHeader("Idempotency-Key") String key,
                                            @AuthenticationPrincipal Jwt jwt) {
        var result = service.create(request, key, new Caller(jwt.getSubject(), jwt.getTokenValue()));
        return ResponseEntity.status(result.replayed() ? 200 : 201)
                .location(URI.create("/orders/" + result.order().id()))
                .header("Cache-Control", "no-store").body(result.order());
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderView> get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(service.get(id, jwt.getSubject()));
    }
}
