package fr.flowershop.orderservice.dto;

import fr.flowershop.orderservice.models.OrderStatus;
import fr.flowershop.orderservice.services.CheckoutException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;

import java.time.Instant;
import java.util.Set;

/** Paramètres stricts : aucun identifiant de propriétaire n'est accepté côté client. */
public record OrderQuery(int page, int size, OrderStatus status, Instant createdFrom, Instant createdBefore, String sort) {
    private static final Set<String> PARAMETERS = Set.of("page", "size", "status", "createdFrom", "createdBefore", "sort");
    private static final Set<String> SORTS = Set.of("createdAt,asc", "createdAt,desc", "totalCents,asc", "totalCents,desc");

    public static OrderQuery parse(MultiValueMap<String, String> parameters) {
        try {
            if (parameters.entrySet().stream().anyMatch(entry -> !PARAMETERS.contains(entry.getKey())
                    || entry.getValue().size() != 1 || entry.getValue().getFirst().isBlank())) {
                throw new IllegalArgumentException();
            }
            int page = Integer.parseInt(parameters.getOrDefault("page", java.util.List.of("0")).getFirst());
            int size = Integer.parseInt(parameters.getOrDefault("size", java.util.List.of("20")).getFirst());
            String sort = parameters.getOrDefault("sort", java.util.List.of("createdAt,desc")).getFirst();
            OrderStatus status = parameters.containsKey("status") ? OrderStatus.valueOf(parameters.getFirst("status")) : null;
            Instant from = parameters.containsKey("createdFrom") ? Instant.parse(parameters.getFirst("createdFrom")) : null;
            Instant before = parameters.containsKey("createdBefore") ? Instant.parse(parameters.getFirst("createdBefore")) : null;
            if (page < 0 || page > 10000 || size < 1 || size > 100 || !SORTS.contains(sort)
                    || from != null && before != null && !from.isBefore(before)) {
                throw new IllegalArgumentException();
            }
            return new OrderQuery(page, size, status, from, before, sort);
        } catch (IllegalArgumentException | java.time.DateTimeException invalid) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_QUERY", "Filtres de commande invalides.");
        }
    }

    public PageRequest pageable() {
        String[] parts = sort.split(",");
        return PageRequest.of(page, size, Sort.by(Sort.Direction.fromString(parts[1]), parts[0]).and(Sort.by("id")));
    }
}
