package fr.flowershop.orderservice.controllers;

import fr.flowershop.orderservice.dto.CreateOrderRequest;
import fr.flowershop.orderservice.dto.OrderView;
import fr.flowershop.orderservice.dto.OrderPage;
import fr.flowershop.orderservice.dto.OrderQuery;
import fr.flowershop.orderservice.dto.OrderDetailView;
import fr.flowershop.orderservice.services.OrderConsultationService;
import org.springframework.util.MultiValueMap;
import fr.flowershop.orderservice.dto.CancelOrderRequest;
import fr.flowershop.orderservice.services.OrderLifecycleService;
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
    private final OrderLifecycleService lifecycle;
    private final OrderConsultationService consultation;

    public OrderController(OrderCreationService service, OrderLifecycleService lifecycle, OrderConsultationService consultation) {
        this.service = service;
        this.lifecycle = lifecycle;
        this.consultation = consultation;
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

    @GetMapping
    public ResponseEntity<OrderPage> list(@RequestParam MultiValueMap<String, String> parameters,
                                         @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(consultation.ownOrders(jwt.getSubject(), OrderQuery.parse(parameters)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderDetailView> get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(consultation.ownOrder(id, jwt.getSubject()));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<OrderView> cancel(@PathVariable UUID id, @Valid @RequestBody CancelOrderRequest request,
                                            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(lifecycle.cancel(id, jwt.getSubject(), request.expectedVersion()));
    }
}
