package fr.flowershop.promotionservice.dto;

import fr.flowershop.promotionservice.models.DiscountType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

public record PromotionRequest(
        @NotBlank @Size(max = 50) String code,
        @NotNull DiscountType discountType,
        @NotNull @DecimalMin("0.01") @DecimalMax("1000000.00")
        @Digits(integer = 10, fraction = 2) BigDecimal value,
        @NotNull OffsetDateTime startDate,
        @NotNull OffsetDateTime endDate,
        boolean active,
        Set<@NotNull UUID> productIds
) {

    @AssertTrue(message = "endDate must be after startDate")
    public boolean hasValidDateRange() {
        return startDate != null && endDate != null && endDate.isAfter(startDate);
    }

    @AssertTrue(message = "a percentage discount must be between 0 and 100")
    public boolean hasValidPercentage() {
        return discountType != DiscountType.PERCENTAGE
                || value != null && value.compareTo(BigDecimal.ZERO) > 0
                && value.compareTo(BigDecimal.valueOf(100)) <= 0;
    }
}
