package fr.flowershop.orderservice.dto;

import fr.flowershop.orderservice.models.Order;
import fr.flowershop.orderservice.models.OrderItem;
import fr.flowershop.orderservice.models.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderView(UUID id, OrderStatus status, String currency, long totalCents, long shippingCents,
                         List<Item> items, Instant createdAt, Instant expiresAt, Long version) {
    public static OrderView from(Order order) {
        return new OrderView(order.getId(), order.getStatus(), order.getCurrency(), order.getTotalCents(),
                order.getShippingCents(), order.getItems().stream().map(Item::from).toList(),
                order.getCreatedAt(), order.getExpiresAt(), order.getVersion());
    }

    public record Item(UUID productId, UUID variantId, String sku, String label, int quantity,
                       long unitPriceCents, BigDecimal vatRate, long discountCents, long totalCents) {
        static Item from(OrderItem item) {
            return new Item(item.getProductId(), item.getVariantId(), item.getSku(), item.getLabel(),
                    item.getQuantity(), item.getUnitPriceCents(), item.getVatRate(), item.getDiscountCents(),
                    item.getTotalCents());
        }
    }
}
