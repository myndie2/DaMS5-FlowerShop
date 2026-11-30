package fr.flowershop.orderservice.services;

import fr.flowershop.orderservice.config.CheckoutProperties;
import fr.flowershop.orderservice.dto.CreateOrderRequest;
import fr.flowershop.orderservice.dto.OrderView;
import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.ports.CheckoutSources.*;
import fr.flowershop.orderservice.repositories.OrderRepository;
import fr.flowershop.orderservice.repositories.OutboxEventRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class OrderCreationService {
    private final OrderRepository orders;
    private final OutboxEventRepository outbox;
    private final CartSource carts;
    private final CatalogSource catalog;
    private final AddressSource addresses;
    private final PromotionSource promotions;
    private final CheckoutProperties settings;
    private final Clock clock;
    private final OrderLifecycleService lifecycle;
    private final TransactionTemplate transaction;

    public OrderCreationService(OrderRepository orders, OutboxEventRepository outbox, CartSource carts,
                                CatalogSource catalog, AddressSource addresses, PromotionSource promotions,
                                CheckoutProperties settings, Clock clock, PlatformTransactionManager manager,
                                OrderLifecycleService lifecycle) {
        this.orders = orders;
        this.outbox = outbox;
        this.carts = carts;
        this.catalog = catalog;
        this.addresses = addresses;
        this.promotions = promotions;
        this.settings = settings;
        this.clock = clock;
        this.lifecycle = lifecycle;
        this.transaction = new TransactionTemplate(manager);
    }

    public record Result(OrderView order, boolean replayed) { }

    public Result create(CreateOrderRequest request, String key, Caller caller) {
        if (!settings.creationEnabled() || settings.shippingCents() == null && request.deliveryMode() != DeliveryMode.STORE_PICKUP) {
            throw CheckoutException.unavailable();
        }
        if (key == null || !key.matches("[A-Za-z0-9._:-]{1,100}")) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY", "Clé d’idempotence invalide.");
        }
        if (request.deliveryMode() != DeliveryMode.STORE_PICKUP && request.deliveryAddressId() == null && request.deliveryAddress() == null) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "ADDRESS_REQUIRED", "Adresse de livraison requise.");
        }
        if (request.deliveryAddressId() != null && request.deliveryAddress() != null) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "ADDRESS_CONFLICT", "Choisissez une seule adresse de livraison.");
        }
        String fingerprint = fingerprint(request);
        Optional<Order> existing = orders.findByCustomerSubjectAndIdempotencyKey(caller.subject(), key);
        if (existing.isPresent()) {
            return replay(existing.get(), fingerprint);
        }
        rejectAlreadyOrdered(request, caller);
        // Aucun appel HTTP dans la transaction de persistance.
        Cart cart = carts.load(request.cartId(), caller);
        validateCart(cart, request, caller);
        AddressSnapshot address = request.deliveryMode() == DeliveryMode.STORE_PICKUP
                ? new AddressSnapshot("Polytech Montpellier", "Bâtiment 31, place Eugène Bataillon",
                        "34095", "Montpellier Cedex 5", "FR")
                : request.deliveryAddress() != null ? manualAddress(request.deliveryAddress())
                : addresses.loadOwned(request.deliveryAddressId(), caller);
        long shippingCents = DeliveryPricing.shippingCents(request.deliveryMode(), address);
        List<OrderLineSnapshot> lines = new ArrayList<>();
        Set<UUID> variants = new HashSet<>();
        for (CartLine item : cart.items()) {
            if (item == null || item.variantId() == null || item.quantity() < 1 || item.quantity() > 1000
                    || !variants.add(item.variantId())) {
                throw CheckoutException.conflict("INVALID_CART", "Le panier contient des lignes invalides.");
            }
            OrderLineSnapshot line = catalog.revalidate(item, caller);
            if (line == null || !item.variantId().equals(line.variantId()) || item.quantity() != line.quantity()
                    || line.discountCents() != 0) {
                throw CheckoutException.unavailable();
            }
            lines.add(line);
        }
        if (request.promotionCode() != null) {
            List<Long> discounts = promotions.discounts(request.promotionCode(), List.copyOf(lines), caller);
            if (discounts == null || discounts.size() != lines.size()) {
                throw CheckoutException.unavailable();
            }
            for (int i = 0; i < lines.size(); i++) {
                OrderLineSnapshot line = lines.get(i);
                Long discount = discounts.get(i);
                if (discount == null || discount < 0 || discount > line.totalCents()) {
                    throw CheckoutException.unavailable();
                }
                lines.set(i, new OrderLineSnapshot(line.productId(), line.variantId(), line.sku(), line.label(),
                        line.quantity(), line.unitPriceCents(), line.vatRate(), discount));
            }
        }
        // Relecture de la version via le contrat existant de Tom ; aucune mutation de son panier.
        validateCart(carts.load(request.cartId(), caller), request, caller);
        // TIMESTAMPTZ conserve six décimales : même valeur avant/après relecture SQL.
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Order order;
        try {
            order = new Order(caller.subject(), request.cartId(), request.cartVersion(), key, address,
                    lines, shippingCents, now,
                    now.plus(settings.paymentWindow()).truncatedTo(ChronoUnit.MICROS), fingerprint, request.deliveryMode());
        } catch (IllegalArgumentException | ArithmeticException exception) {
            throw CheckoutException.conflict("INVALID_TOTAL", "Le montant de cette commande n’est pas payable.");
        }
        try {
            return transaction.execute(status -> {
                Order persisted = orders.saveAndFlush(order);
                lifecycle.onCreated(persisted, now);
                outbox.saveAndFlush(new OutboxEvent(persisted.getId(), "order.created",
                        Map.of("orderId", persisted.getId().toString()), now));
                return new Result(OrderView.from(persisted), false);
            });
        } catch (DataIntegrityViolationException conflict) {
            // La transaction perdante est déjà annulée avant de relire le résultat gagnant.
            Optional<Order> winner = orders.findByCustomerSubjectAndIdempotencyKey(caller.subject(), key);
            if (winner.isPresent()) {
                return replay(winner.get(), fingerprint);
            }
            rejectAlreadyOrdered(request, caller);
            throw CheckoutException.unavailable();
        }
    }

    public OrderView get(UUID id, String subject) {
        return orders.findByIdAndCustomerSubject(id, subject).map(OrderView::from)
                .orElseThrow(() -> new CheckoutException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Commande introuvable."));
    }

    private Result replay(Order order, String fingerprint) {
        if (!fingerprint.equals(order.getRequestFingerprint())) {
            throw CheckoutException.conflict("IDEMPOTENCY_CONFLICT", "Cette clé correspond à une autre demande.");
        }
        return new Result(OrderView.from(order), true);
    }

    private void rejectAlreadyOrdered(CreateOrderRequest request, Caller caller) {
        if (orders.existsByCustomerSubjectAndCartIdAndCartVersion(caller.subject(), request.cartId(), request.cartVersion())) {
            throw CheckoutException.conflict("CART_ALREADY_ORDERED", "Cette version du panier a déjà été commandée.");
        }
    }

    private void validateCart(Cart cart, CreateOrderRequest request, Caller caller) {
        if (cart == null || !request.cartId().equals(cart.id()) || !caller.subject().equals(cart.ownerSubject())) {
            throw new CheckoutException(HttpStatus.NOT_FOUND, "CART_NOT_FOUND", "Panier introuvable.");
        }
        if (cart.version() != request.cartVersion()) {
            throw CheckoutException.conflict("CART_CHANGED", "Le panier a changé ; recharge-le avant de commander.");
        }
        if (cart.items() == null || cart.items().isEmpty() || cart.items().size() > 100) {
            throw CheckoutException.conflict("INVALID_CART", "Le panier est vide ou dépasse la limite de 100 lignes.");
        }
    }

    private static AddressSnapshot manualAddress(CreateOrderRequest.ManualAddress address) {
        try {
            return new AddressSnapshot(address.recipient(), address.addressLine(), address.postalCode(),
                    address.city(), address.countryCode());
        } catch (IllegalArgumentException | NullPointerException invalid) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "INVALID_ADDRESS", "Adresse de livraison invalide.");
        }
    }

    private static String fingerprintPart(String value) {
        return value == null ? "-1:" : value.length() + ":" + value;
    }

    private String fingerprint(CreateOrderRequest request) {
        String canonical = request.cartId() + "\n" + request.cartVersion() + "\n" + request.deliveryAddressId()
                + "\n" + Objects.toString(request.promotionCode(), "");
        if (request.deliveryMode() != null) { canonical += "\n" + request.deliveryMode().name(); }
        if (request.deliveryAddress() != null) {
            var address = request.deliveryAddress();
            canonical += "\nmanual:" + fingerprintPart(address.recipient()) + fingerprintPart(address.addressLine())
                    + fingerprintPart(address.postalCode()) + fingerprintPart(address.city())
                    + fingerprintPart(address.countryCode());
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 indisponible.", exception);
        }
    }
}
