package fr.flowershop.orderservice.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;
import java.util.UUID;

public record CreateOrderRequest(@NotNull UUID cartId, @NotNull @Min(0) Long cartVersion,
                                 @NotNull UUID deliveryAddressId,
                                 @Size(max = 50) @Pattern(regexp = ".*\\S.*") String promotionCode) {
    public CreateOrderRequest {
        if (promotionCode != null) {
            promotionCode = promotionCode.trim().toUpperCase(Locale.ROOT);
        }
    }
}
