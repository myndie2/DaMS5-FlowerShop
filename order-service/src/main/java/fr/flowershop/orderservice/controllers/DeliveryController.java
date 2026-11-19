package fr.flowershop.orderservice.controllers;

import fr.flowershop.orderservice.models.DeliveryStatus;
import fr.flowershop.orderservice.services.DeliveryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name = "flowershop.orders.delivery-enabled", havingValue = "true")
public class DeliveryController {
    public record Change(@NotNull DeliveryStatus status, @NotNull @PositiveOrZero Long expectedVersion,
                         String carrier, String trackingNumber) { }
    private final DeliveryService delivery;
    public DeliveryController(DeliveryService delivery) { this.delivery = delivery; }

    @GetMapping("/orders/{orderId}/delivery")
    public ResponseEntity<DeliveryService.View> get(@PathVariable UUID orderId, @AuthenticationPrincipal Jwt user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(delivery.get(orderId, user.getSubject(), false));
    }

    @GetMapping("/orders/{orderId}/delivery/history")
    public ResponseEntity<List<DeliveryService.History>> history(@PathVariable UUID orderId, @AuthenticationPrincipal Jwt user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(delivery.history(orderId, user.getSubject(), false));
    }

    @PostMapping("/admin/orders/{orderId}/delivery")
    public ResponseEntity<DeliveryService.View> ensure(@PathVariable UUID orderId, @AuthenticationPrincipal Jwt user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(delivery.ensure(orderId, user.getSubject()));
    }

    @GetMapping("/admin/orders/{orderId}/delivery")
    public ResponseEntity<DeliveryService.View> admin(@PathVariable UUID orderId, @AuthenticationPrincipal Jwt user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(delivery.get(orderId, user.getSubject(), true));
    }

    @GetMapping("/admin/orders/{orderId}/delivery/history")
    public ResponseEntity<List<DeliveryService.History>> adminHistory(@PathVariable UUID orderId, @AuthenticationPrincipal Jwt user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(delivery.history(orderId, user.getSubject(), true));
    }

    @PatchMapping("/admin/orders/{orderId}/delivery")
    public ResponseEntity<DeliveryService.View> transition(@PathVariable UUID orderId, @Valid @RequestBody Change change,
                                                            @AuthenticationPrincipal Jwt user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(delivery.transition(orderId, change.status(),
                change.expectedVersion(), change.carrier(), change.trackingNumber(), user.getSubject()));
    }
}
