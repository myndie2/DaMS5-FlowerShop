package fr.flowershop.orderservice.dto;

import fr.flowershop.orderservice.models.Order;
import fr.flowershop.orderservice.models.OrderStatus;
import org.springframework.data.domain.Page;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderPage(List<Summary> content, int page, int size, long totalElements, int totalPages) {
    public static OrderPage from(Page<Order> orders) {
        return new OrderPage(orders.getContent().stream().map(Summary::from).toList(), orders.getNumber(),
                orders.getSize(), orders.getTotalElements(), orders.getTotalPages());
    }

    public record Summary(UUID id, OrderStatus status, String currency, long itemsTotalCents, long shippingCents,
                          long totalCents, Instant createdAt, Instant expiresAt, Long version) {
        static Summary from(Order order) {
            return new Summary(order.getId(), order.getStatus(), order.getCurrency(), order.getItemsTotalCents(),
                    order.getShippingCents(), order.getTotalCents(), order.getCreatedAt(), order.getExpiresAt(), order.getVersion());
        }
    }
}
