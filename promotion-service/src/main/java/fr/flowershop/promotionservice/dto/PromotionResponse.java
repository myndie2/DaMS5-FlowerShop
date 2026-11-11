package fr.flowershop.promotionservice.dto;

import fr.flowershop.promotionservice.models.DiscountType;
import fr.flowershop.promotionservice.models.Promotion;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

public record PromotionResponse(
        UUID promotionId,
        String code,
        DiscountType discountType,
        BigDecimal value,
        OffsetDateTime startDate,
        OffsetDateTime endDate,
        boolean active,
        Set<UUID> productIds
) {

    public static PromotionResponse from(Promotion promotion) {
        return new PromotionResponse(
                promotion.getPromotionId(),
                promotion.getCode(),
                promotion.getDiscountType(),
                promotion.getValue(),
                promotion.getStartDate(),
                promotion.getEndDate(),
                promotion.isActive(),
                promotion.getProductIds()
        );
    }
}
