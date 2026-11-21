package fr.flowershop.orderservice.dto;

import fr.flowershop.orderservice.models.Order;
import fr.flowershop.orderservice.models.OrderItem;
import fr.flowershop.orderservice.models.OrderStatus;
import fr.flowershop.orderservice.models.DeliveryMode;
import fr.flowershop.orderservice.models.AddressSnapshot;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderView(UUID id, OrderStatus status, String currency, long totalCents, long shippingCents,
                         List<Item> items, Instant createdAt, Instant expiresAt, Long version, DeliveryMode deliveryMode, PickupAddress pickupAddress) {
    public static OrderView from(Order order) {
        return new OrderView(order.getId(), order.getStatus(), order.getCurrency(), order.getTotalCents(),
                order.getShippingCents(), order.getItems().stream().map(Item::from).toList(),
                order.getCreatedAt(), order.getExpiresAt(), order.getVersion(), order.getDeliveryMode(),
                order.getDeliveryMode() == DeliveryMode.STORE_PICKUP ? PickupAddress.from(order.getAddress()) : null);
    }

    public record PickupAddress(String recipient, String addressLine, String postalCode, String city, String countryCode) {
        static PickupAddress from(AddressSnapshot address) {
            return new PickupAddress(address.getRecipient(), address.getAddressLine(), address.getPostalCode(),
                    address.getCity(), address.getCountryCode());
        }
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
