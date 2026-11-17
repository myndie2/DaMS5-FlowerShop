package fr.flowershop.promotionservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record DiscountRequest(
        @NotEmpty List<@NotNull @Valid DiscountItem> items
) {
}
