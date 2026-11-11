package fr.flowershop.promotionservice.services;

import fr.flowershop.promotionservice.dto.DiscountRequest;
import fr.flowershop.promotionservice.dto.DiscountItem;
import fr.flowershop.promotionservice.dto.DiscountResponse;
import fr.flowershop.promotionservice.dto.PromotionRequest;
import fr.flowershop.promotionservice.dto.PromotionResponse;
import fr.flowershop.promotionservice.models.DiscountType;
import fr.flowershop.promotionservice.models.Promotion;
import fr.flowershop.promotionservice.repositories.PromotionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class PromotionService {

    private final PromotionRepository promotionRepository;

    public PromotionService(PromotionRepository promotionRepository) {
        this.promotionRepository = promotionRepository;
    }

    @Transactional(readOnly = true)
    public List<PromotionResponse> findAll() {
        return promotionRepository.findAll().stream()
                .map(PromotionResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PromotionResponse findById(UUID promotionId) {
        return PromotionResponse.from(getPromotion(promotionId));
    }

    @Transactional
    public PromotionResponse create(PromotionRequest request) {
        ensureCodeIsAvailable(request.code(), null);
        Promotion promotion = new Promotion();
        apply(request, promotion);
        return PromotionResponse.from(promotionRepository.save(promotion));
    }

    @Transactional
    public PromotionResponse update(UUID promotionId, PromotionRequest request) {
        Promotion promotion = getPromotion(promotionId);
        ensureCodeIsAvailable(request.code(), promotionId);
        apply(request, promotion);
        return PromotionResponse.from(promotionRepository.save(promotion));
    }

    @Transactional
    public void delete(UUID promotionId) {
        if (!promotionRepository.existsById(promotionId)) {
            throw notFound(promotionId);
        }
        promotionRepository.deleteById(promotionId);
    }

    @Transactional(readOnly = true)
    public DiscountResponse calculateDiscount(String code, DiscountRequest request) {
        Promotion promotion = promotionRepository.findByCodeIgnoreCase(code.trim())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Promotion code not found"));
        BigDecimal subtotal = calculateSubtotal(request);
        BigDecimal eligibleSubtotal = calculateEligibleSubtotal(promotion, request);
        boolean eligible = isPromotionActive(promotion) && eligibleSubtotal.signum() > 0;
        BigDecimal discount = eligible ? calculateAmount(promotion, eligibleSubtotal) : money(BigDecimal.ZERO);
        BigDecimal total = money(subtotal.subtract(discount).max(BigDecimal.ZERO));
        return new DiscountResponse(promotion.getCode(), eligible, subtotal, discount, total);
    }

    private void ensureCodeIsAvailable(String code, UUID promotionId) {
        promotionRepository.findByCodeIgnoreCase(code.trim())
                .filter(existing -> !existing.getPromotionId().equals(promotionId))
                .ifPresent(existing -> {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT, "Promotion code already exists");
                });
    }

    private Promotion getPromotion(UUID promotionId) {
        return promotionRepository.findById(promotionId)
                .orElseThrow(() -> notFound(promotionId));
    }

    private ResponseStatusException notFound(UUID promotionId) {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND, "Promotion not found: " + promotionId);
    }

    private void apply(PromotionRequest request, Promotion promotion) {
        promotion.setCode(request.code());
        promotion.setDiscountType(request.discountType());
        promotion.setValue(request.value());
        promotion.setStartDate(request.startDate());
        promotion.setEndDate(request.endDate());
        promotion.setActive(request.active());
        promotion.setProductIds(request.productIds());
    }

    private boolean isPromotionActive(Promotion promotion) {
        OffsetDateTime now = OffsetDateTime.now();
        boolean inPeriod = !now.isBefore(promotion.getStartDate())
                && now.isBefore(promotion.getEndDate());
        return promotion.isActive() && inPeriod;
    }

    private BigDecimal calculateSubtotal(DiscountRequest request) {
        return money(request.items().stream()
                .map(this::calculateLineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private BigDecimal calculateEligibleSubtotal(Promotion promotion, DiscountRequest request) {
        return money(request.items().stream()
                .filter(item -> promotion.getProductIds().isEmpty()
                        || promotion.getProductIds().contains(item.productId()))
                .map(this::calculateLineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private BigDecimal calculateLineTotal(DiscountItem item) {
        return item.unitPrice().multiply(BigDecimal.valueOf(item.quantity()));
    }

    private BigDecimal calculateAmount(Promotion promotion, BigDecimal subtotal) {
        BigDecimal amount;
        if (promotion.getDiscountType() == DiscountType.PERCENTAGE) {
            amount = subtotal.multiply(promotion.getValue())
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        } else {
            amount = promotion.getValue();
        }
        return money(amount.min(subtotal));
    }

    private BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
