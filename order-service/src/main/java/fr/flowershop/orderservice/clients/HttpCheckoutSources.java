package fr.flowershop.orderservice.clients;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import fr.flowershop.orderservice.config.CheckoutProperties;
import fr.flowershop.orderservice.models.AddressSnapshot;
import fr.flowershop.orderservice.models.Money;
import fr.flowershop.orderservice.models.OrderLineSnapshot;
import fr.flowershop.orderservice.ports.CheckoutSources.*;
import fr.flowershop.orderservice.services.CheckoutException;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import java.util.function.Supplier;

/** Lecture exclusive des API déjà présentes ; aucune modification de CartService. */
public class HttpCheckoutSources {
    private final CheckoutProperties settings;
    private final JdkClientHttpRequestFactory factory;
    private final CatalogTokens catalogTokens;
    private final RestClient.Builder restBuilder;

    public HttpCheckoutSources(CheckoutProperties settings, CatalogTokens catalogTokens) {
        this(settings, catalogTokens, RestClient.builder());
    }

    public HttpCheckoutSources(CheckoutProperties settings, CatalogTokens catalogTokens, RestClient.Builder restBuilder) {
        this.restBuilder = restBuilder;
        this.settings = settings;
        this.catalogTokens = catalogTokens;
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(3));
    }

    public Cart cart(UUID expectedId, Caller caller) {
        return remote(caller, () -> {
            // /me utilise l'identité du JWT ; on ne transmet jamais un ownerId choisi par le client.
            CartPayload payload = client(settings.cartBaseUrl(), caller).get().uri("/carts/me")
                    .retrieve().body(CartPayload.class);
            if (payload == null || payload.cartId() == null || payload.version() == null || payload.items() == null
                    || payload.items().stream().anyMatch(Objects::isNull)) {
                throw CheckoutException.unavailable();
            }
            if (!expectedId.equals(payload.cartId())) {
                throw new CheckoutException(HttpStatus.NOT_FOUND, "CART_NOT_FOUND", "Panier introuvable.");
            }
            return new Cart(payload.cartId(), payload.version(), caller.subject(), payload.items().stream()
                    .map(item -> new CartLine(item.variantId(), item.quantity() == null ? 0 : item.quantity())).toList());
        });
    }

    public OrderLineSnapshot catalog(CartLine line, Caller caller) {
        return remote(caller, () -> {
            // Le client normal n'a pas accès aux prix HT et quantités de gestion.
            Caller technical = new Caller("order-service", catalogTokens.get(factory));
            RestClient client = client(settings.catalogBaseUrl(), technical);
            Variant variant = client.get().uri("/variants/{id}", line.variantId()).retrieve().body(Variant.class);
            if (variant == null || !line.variantId().equals(variant.variantId()) || variant.productId() == null) {
                throw CheckoutException.unavailable();
            }
            Product product = client.get().uri("/products/{id}", variant.productId()).retrieve().body(Product.class);
            Price price = client.get().uri("/variants/{id}/price", line.variantId()).retrieve().body(Price.class);
            Stock stock = client.get().uri("/variants/{id}/stock", line.variantId()).retrieve().body(Stock.class);
            if (product == null || !variant.productId().equals(product.productId()) || price == null
                    || !line.variantId().equals(price.variantId()) || stock == null
                    || !line.variantId().equals(stock.variantId()) || price.currency() == null
                    || !"eur".equalsIgnoreCase(price.currency()) || price.amountHt() == null || price.vatRate() == null
                    || price.amountTtc() == null || price.vatRate().signum() < 0
                    || price.vatRate().compareTo(BigDecimal.valueOf(100)) > 0) {
                throw CheckoutException.unavailable();
            }
            if (!Boolean.TRUE.equals(variant.active()) || !Boolean.TRUE.equals(product.active())
                    || !Boolean.TRUE.equals(stock.available()) || stock.quantity() == null || stock.quantity() < line.quantity()) {
                throw CheckoutException.conflict("ITEM_UNAVAILABLE", "Une variante n’est plus disponible dans cette quantité.");
            }
            BigDecimal ttc = price.amountHt().multiply(BigDecimal.ONE.add(price.vatRate().movePointLeft(2)))
                    .setScale(2, RoundingMode.HALF_UP);
            if (ttc.compareTo(price.amountTtc()) != 0) {
                throw CheckoutException.unavailable();
            }
            return new OrderLineSnapshot(product.productId(), variant.variantId(), variant.sku(), product.name(),
                    line.quantity(), Money.toCents(ttc), price.vatRate(), 0);
        });
    }

    public AddressSnapshot address(UUID addressId, Caller caller) {
        return remote(caller, () -> {
            RestClient client = client(settings.userBaseUrl(), caller);
            List<Address> owned = client.get().uri("/api/v1/users/addresses").retrieve()
                    .body(new ParameterizedTypeReference<List<Address>>() { });
            if (owned == null) {
                throw CheckoutException.unavailable();
            }
            Address address = owned.stream().filter(item -> item != null && addressId.equals(item.id())).findFirst()
                    .orElseThrow(() -> new CheckoutException(HttpStatus.NOT_FOUND, "ADDRESS_NOT_FOUND", "Adresse introuvable."));
            Profile profile = client.get().uri("/api/v1/users/profile").retrieve().body(Profile.class);
            if (profile == null || profile.firstName() == null || profile.lastName() == null) {
                throw CheckoutException.unavailable();
            }
            String addressLine = address.address();
            if (addressLine == null || addressLine.isBlank() || address.country() == null
                    || !address.country().matches("(?i)[a-z]{2}")) {
                throw CheckoutException.conflict("ADDRESS_INVALID", "Complète l’adresse avec un code pays à deux lettres.");
            }
            if (address.addressLine2() != null && !address.addressLine2().isBlank()) {
                addressLine += "\n" + address.addressLine2();
            }
            return new AddressSnapshot(profile.firstName() + " " + profile.lastName(), addressLine,
                    address.postalCode(), address.city(), address.country().toUpperCase(Locale.ROOT));
        });
    }

    public List<Long> promotions(String code, List<OrderLineSnapshot> lines, Caller caller) {
        return remote(caller, () -> {
            RestClient client = client(settings.promotionBaseUrl(), caller);
            Discount full = discount(client, code, lines);
            if (!Boolean.TRUE.equals(full.eligible())) {
                throw CheckoutException.conflict("PROMOTION_INVALID", "Cette promotion n’est plus applicable.");
            }
            // L'API actuelle ne retourne pas les lignes éligibles. On les détermine par produit
            // avec son endpoint de validation existant, sans modifier PromotionService.
            Map<UUID, Boolean> eligible = new HashMap<>();
            for (UUID product : lines.stream().map(OrderLineSnapshot::productId).distinct().toList()) {
                caller.checkBudget();
                List<OrderLineSnapshot> group = lines.stream().filter(line -> product.equals(line.productId())).toList();
                eligible.put(product, Boolean.TRUE.equals(discount(client, code, group).eligible()));
            }
            List<Long> weights = lines.stream().map(line -> eligible.get(line.productId()) ? line.totalCents() : 0L).toList();
            return allocate(Money.toCents(full.discountAmount()), weights);
        });
    }

    private Discount discount(RestClient client, String code, List<OrderLineSnapshot> lines) {
        List<DiscountItem> items = lines.stream().map(line -> new DiscountItem(line.productId(),
                Money.fromCents(line.unitPriceCents()), line.quantity())).toList();
        Discount result = client.post().uri(builder -> builder.path("/promotions/validate")
                        .queryParam("code", "{code}").build(code))
                .body(new DiscountRequest(items)).retrieve().body(Discount.class);
        long subtotal = lines.stream().mapToLong(OrderLineSnapshot::totalCents).reduce(0, Math::addExact);
        if (result == null || result.code() == null || !code.equalsIgnoreCase(result.code()) || result.eligible() == null
                || Money.toCents(result.subtotal()) != subtotal || Money.toCents(result.discountAmount()) > subtotal
                || Money.toCents(result.total()) != subtotal - Money.toCents(result.discountAmount())
                || !result.eligible() && Money.toCents(result.discountAmount()) != 0) {
            throw CheckoutException.unavailable();
        }
        return result;
    }

    /** Répartition exacte au prorata, reliquats attribués dans l'ordre des lignes. */
    public static List<Long> allocate(long discount, List<Long> weights) {
        long total = weights.stream().reduce(0L, Math::addExact);
        if (discount < 0 || discount > total || total <= 0 || weights.stream().anyMatch(weight -> weight < 0)) {
            throw CheckoutException.unavailable();
        }
        List<Long> allocated = new ArrayList<>();
        List<BigInteger> remainders = new ArrayList<>();
        long assigned = 0;
        for (long weight : weights) {
            BigInteger[] part = BigInteger.valueOf(discount).multiply(BigInteger.valueOf(weight))
                    .divideAndRemainder(BigInteger.valueOf(total));
            allocated.add(part[0].longValueExact());
            remainders.add(part[1]);
            assigned = Math.addExact(assigned, part[0].longValueExact());
        }
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < weights.size(); i++) {
            indices.add(i);
        }
        indices.sort((a, b) -> remainders.get(b).compareTo(remainders.get(a)));
        for (int i = 0; i < discount - assigned; i++) {
            int index = indices.get(i);
            allocated.set(index, allocated.get(index) + 1);
        }
        return List.copyOf(allocated);
    }

    private RestClient client(String baseUrl, Caller caller) {
        caller.checkBudget();
        if (baseUrl == null || baseUrl.isBlank()) {
            throw CheckoutException.unavailable();
        }
        URI uri = URI.create(baseUrl);
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
            throw CheckoutException.unavailable();
        }
        return restBuilder.clone().baseUrl(baseUrl).requestFactory(factory)
                .defaultHeaders(headers -> {
                    headers.setBearerAuth(caller.bearerToken());
                    String correlationId = org.slf4j.MDC.get("correlationId");
                    if (correlationId != null) { headers.set("X-Correlation-ID", correlationId); }
                }).build();
    }

    private <T> T remote(Caller caller, Supplier<T> action) {
        caller.checkBudget();
        try {
            T result = action.get();
            caller.checkBudget();
            return result;
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                throw CheckoutException.conflict("CHECKOUT_RESOURCE_CHANGED", "Une ressource nécessaire n’est plus disponible.");
            }
            throw CheckoutException.unavailable();
        } catch (RestClientException | IllegalArgumentException | ArithmeticException exception) {
            throw CheckoutException.unavailable();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CartPayload(UUID cartId, Long version, List<CartItem> items) { }
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CartItem(UUID variantId, Integer quantity) { }
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Variant(UUID variantId, UUID productId, String sku, Boolean active) { }
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Product(UUID productId, String name, Boolean active) { }
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Price(UUID variantId, BigDecimal amountHt, BigDecimal amountTtc, BigDecimal vatRate, String currency) { }
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Stock(UUID variantId, Integer quantity, Boolean available) { }
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Address(UUID id, String address, String addressLine2, String postalCode, String city, String country) { }
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Profile(String firstName, String lastName) { }
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Discount(String code, Boolean eligible, BigDecimal subtotal, BigDecimal discountAmount, BigDecimal total) { }
    private record DiscountItem(UUID productId, BigDecimal unitPrice, int quantity) { }
    private record DiscountRequest(List<DiscountItem> items) { }
}
