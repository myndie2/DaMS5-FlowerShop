package fr.flowershop.orderservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import fr.flowershop.orderservice.models.DeliveryMode;

import java.util.Locale;
import java.util.UUID;

public record CreateOrderRequest(@NotNull UUID cartId, @NotNull @Min(0) Long cartVersion,
                                 UUID deliveryAddressId,
                                 @Size(max = 50) @Pattern(regexp = ".*\\S.*") String promotionCode, DeliveryMode deliveryMode, @Valid ManualAddress deliveryAddress) {
    public record ManualAddress(@NotBlank @Size(max = 200) String recipient,
                                @NotBlank @Size(max = 300) String addressLine,
                                @NotBlank @Size(max = 20) String postalCode,
                                @NotBlank @Size(max = 120) String city,
                                @NotBlank @Pattern(regexp = "[A-Z]{2}") String countryCode) { }

    public CreateOrderRequest(UUID cartId, Long cartVersion, UUID deliveryAddressId, String promotionCode, DeliveryMode deliveryMode) {
        this(cartId, cartVersion, deliveryAddressId, promotionCode, deliveryMode, null);
    }
    public CreateOrderRequest(UUID cartId, Long cartVersion, UUID deliveryAddressId, String promotionCode) {
        this(cartId, cartVersion, deliveryAddressId, promotionCode, null);
    }
    public CreateOrderRequest {
        if (promotionCode != null) {
            promotionCode = promotionCode.trim().toUpperCase(Locale.ROOT);
        }
    }
}
