package fr.flowershop.orderservice.controllers;

import fr.flowershop.orderservice.services.CheckoutException;
import fr.flowershop.orderservice.services.PaymentPreparation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@ConditionalOnProperty(name = "flowershop.orders.payments-enabled", havingValue = "true")
public class PaymentController {
    private final PaymentPreparation payments;
    public PaymentController(PaymentPreparation payments) { this.payments = payments; }

    @PostMapping("/orders/{id}/payments")
    public ResponseEntity<PaymentPreparation.Response> prepare(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String key, @RequestBody(required = false) byte[] body) {
        if (body != null && body.length > 0) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "UNEXPECTED_BODY", "Un corps de requête est interdit.");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(payments.prepare(id, jwt.getSubject(), key));
    }
}
