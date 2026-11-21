package fr.flowershop.promotionservice.unit.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.promotionservice.services.PromotionService;
import fr.flowershop.promotionservice.dto.DiscountRequest;
import fr.flowershop.promotionservice.dto.DiscountResponse;
import fr.flowershop.promotionservice.dto.DiscountItem;
import fr.flowershop.promotionservice.dto.PromotionRequest;
import fr.flowershop.promotionservice.models.DiscountType;
import fr.flowershop.promotionservice.models.Promotion;
import fr.flowershop.promotionservice.repositories.PromotionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("unit")
class PromotionServiceUnitTest {

    @Mock
    private PromotionRepository promotionRepository;

    private PromotionService promotionService;

    @BeforeEach
    void setUp() {
        promotionService = new PromotionService(promotionRepository);
    }

    @Test
    void calculatesPercentageDiscountForMatchingProduct() {
        UUID eligibleProductId = UUID.randomUUID();
        UUID ineligibleProductId = UUID.randomUUID();
        Promotion promotion = promotion("SPRING25", DiscountType.PERCENTAGE, "25",
                Set.of(eligibleProductId));
        when(promotionRepository.findByCodeIgnoreCase("spring25"))
                .thenReturn(Optional.of(promotion));

        DiscountResponse result = promotionService.calculateDiscount(
                " spring25 ",
                new DiscountRequest(List.of(
                        new DiscountItem(eligibleProductId, new BigDecimal("40"), 1),
                        new DiscountItem(ineligibleProductId, new BigDecimal("60"), 1))));

        assertThat(result.eligible()).isTrue();
        assertThat(result.subtotal()).isEqualByComparingTo("100.00");
        assertThat(result.discountAmount()).isEqualByComparingTo("10.00");
        assertThat(result.total()).isEqualByComparingTo("90.00");
    }

    @Test
    void doesNotApplyTargetedPromotionWhenNoCartItemMatches() {
        UUID targetedProductId = UUID.randomUUID();
        Promotion promotion = promotion("TARGETED", DiscountType.PERCENTAGE, "25",
                Set.of(targetedProductId));
        when(promotionRepository.findByCodeIgnoreCase("TARGETED"))
                .thenReturn(Optional.of(promotion));

        DiscountResponse result = promotionService.calculateDiscount(
                "TARGETED",
                new DiscountRequest(List.of(
                        new DiscountItem(UUID.randomUUID(), new BigDecimal("80"), 1))));

        assertThat(result.eligible()).isFalse();
        assertThat(result.discountAmount()).isEqualByComparingTo("0.00");
        assertThat(result.total()).isEqualByComparingTo("80.00");
    }

    @Test
    void doesNotApplyExpiredPromotion() {
        Promotion promotion = promotion(
                "EXPIRED", DiscountType.FIXED_AMOUNT, "10", Set.of());
        promotion.setStartDate(OffsetDateTime.now().minusDays(3));
        promotion.setEndDate(OffsetDateTime.now().minusDays(1));
        when(promotionRepository.findByCodeIgnoreCase("EXPIRED"))
                .thenReturn(Optional.of(promotion));

        DiscountResponse result = promotionService.calculateDiscount(
                "EXPIRED", new DiscountRequest(List.of(
                        new DiscountItem(UUID.randomUUID(), new BigDecimal("30"), 1))));

        assertThat(result.eligible()).isFalse();
        assertThat(result.discountAmount()).isEqualByComparingTo("0.00");
    }

    private Promotion promotion(String code, DiscountType type, String value, Set<UUID> products) {
        Promotion promotion = new Promotion();
        promotion.setCode(code);
        promotion.setDiscountType(type);
        promotion.setValue(new BigDecimal(value));
        promotion.setStartDate(OffsetDateTime.now().minusDays(1));
        promotion.setEndDate(OffsetDateTime.now().plusDays(1));
        promotion.setActive(true);
        promotion.setProductIds(products);
        return promotion;
    }
}
