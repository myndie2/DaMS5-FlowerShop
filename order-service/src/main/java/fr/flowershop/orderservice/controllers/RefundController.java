package fr.flowershop.orderservice.controllers;

import fr.flowershop.orderservice.services.RefundExecution;
import fr.flowershop.orderservice.services.RefundRequests;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name = "flowershop.orders.refunds-enabled", havingValue = "true")
public class RefundController {
    private final RefundRequests requests;
    private final RefundExecution execution;

    public RefundController(RefundRequests requests, RefundExecution execution) { this.requests = requests; this.execution = execution; }

    public record RefundRequest(@NotNull UUID paymentId, @Positive long amountCents,
                                @NotBlank @Size(max = 255) String reason) { }

    @PostMapping("/orders/{orderId}/refunds")
    public ResponseEntity<RefundRequests.View> create(@PathVariable UUID orderId,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody RefundRequest body,
            @AuthenticationPrincipal Jwt user) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).cacheControl(CacheControl.noStore())
                .body(requests.create(orderId, body.paymentId(), body.amountCents(), body.reason(), key, user.getSubject()));
    }

    @GetMapping("/orders/{orderId}/refunds")
    public ResponseEntity<List<RefundRequests.View>> own(@PathVariable UUID orderId, @AuthenticationPrincipal Jwt user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(requests.list(orderId, user.getSubject(), false));
    }

    @GetMapping("/admin/orders/{orderId}/refunds")
    public ResponseEntity<List<RefundRequests.View>> admin(@PathVariable UUID orderId, @AuthenticationPrincipal Jwt user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(requests.list(orderId, user.getSubject(), true));
    }

    @PostMapping("/admin/orders/{orderId}/refunds/{refundId}/reject")
    public ResponseEntity<RefundRequests.View> reject(@PathVariable UUID orderId, @PathVariable UUID refundId,
                                                      @AuthenticationPrincipal Jwt user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(requests.decide(orderId, refundId, false, user.getSubject()));
    }

    @PostMapping("/admin/orders/{orderId}/refunds/{refundId}/approve")
    public ResponseEntity<RefundRequests.View> approve(@PathVariable UUID orderId, @PathVariable UUID refundId,
                                                       @AuthenticationPrincipal Jwt user) {
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore())
                .body(execution.approve(orderId, refundId, user.getSubject()));
    }
}
