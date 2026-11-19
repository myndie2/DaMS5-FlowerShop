package fr.flowershop.orderservice.controllers;

import com.stripe.exception.SignatureVerificationException;
import com.stripe.net.Webhook;
import fr.flowershop.orderservice.services.StripeWebhookService;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.util.regex.Pattern;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@RestController
@ConditionalOnProperty(name = "flowershop.orders.webhook-enabled", havingValue = "true")
public class StripeWebhookController {
    private static final int MAX_BYTES = 1024 * 1024;
    private static final Pattern SIGNING_TIME = Pattern.compile("(?:^|,)t=([0-9]+)(?:,|$)");
    private static final long TOLERANCE_SECONDS = 300;
    private final Clock clock;
    private final String secret;
    private final ObjectMapper mapper;
    private final StripeWebhookService service;

    public StripeWebhookController(@Value("${STRIPE_WEBHOOK_SECRET:}") String secret, ObjectMapper mapper,
                                   StripeWebhookService service, Clock clock) {
        if (!secret.startsWith("whsec_") || secret.length() <= 6) {
            throw new IllegalArgumentException("Secret de signature Stripe requis.");
        }
        this.clock = clock;
        this.secret = secret;
        this.mapper = mapper;
        this.service = service;
    }

    @PostMapping(path = "/webhooks/stripe", consumes = "application/json")
    public ResponseEntity<Void> receive(@RequestHeader("Stripe-Signature") String signature,
                                        HttpServletRequest request) throws IOException {
        byte[] raw = request.getInputStream().readNBytes(MAX_BYTES + 1);
        if (raw.length > MAX_BYTES) { return ResponseEntity.status(413).build(); }
        String payload;
        try {
            payload = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString();
            Webhook.Signature.verifyHeader(payload, signature, secret, TOLERANCE_SECONDS, clock);
            var timestamp = SIGNING_TIME.matcher(signature);
            if (!timestamp.find() || Long.parseLong(timestamp.group(1)) > clock.instant().getEpochSecond() + TOLERANCE_SECONDS) {
                return ResponseEntity.badRequest().build();
            }
        } catch (SignatureVerificationException | IllegalArgumentException | IndexOutOfBoundsException | java.nio.charset.CharacterCodingException ex) {
            return ResponseEntity.badRequest().build();
        }
        tools.jackson.databind.JsonNode event;
        try {
            event = mapper.readTree(payload);
        } catch (JacksonException invalid) {
            return ResponseEntity.badRequest().build();
        }
        service.process(event);
        return ResponseEntity.ok().build();
    }
}
