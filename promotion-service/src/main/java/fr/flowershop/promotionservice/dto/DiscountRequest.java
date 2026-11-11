package fr.flowershop.promotionservice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record DiscountRequest(
        @NotEmpty List<@Valid DiscountItem> items
) {
}
