package fr.flowershop.orderservice.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import fr.flowershop.orderservice.models.DeliveryMode;

import java.util.Locale;
import java.util.UUID;

public record CreateOrderRequest(@NotNull UUID cartId, @NotNull @Min(0) Long cartVersion,
                                 UUID deliveryAddressId,
                                 @Size(max = 50) @Pattern(regexp = ".*\\S.*") String promotionCode, DeliveryMode deliveryMode) {
    public CreateOrderRequest(UUID cartId, Long cartVersion, UUID deliveryAddressId, String promotionCode) {
        this(cartId, cartVersion, deliveryAddressId, promotionCode, null);
    }
    public CreateOrderRequest {
        if (promotionCode != null) {
            promotionCode = promotionCode.trim().toUpperCase(Locale.ROOT);
        }
    }
}
