package fr.flowershop.cartservice.clients;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface PromotionClient {

    Discount validate(String code, List<DiscountItem> items);

    record Discount(
            String code,
            boolean eligible,
            BigDecimal subtotal,
            BigDecimal discountAmount,
            BigDecimal total
    ) {
    }

    record DiscountItem(
            UUID productId,
            BigDecimal unitPrice,
            int quantity
    ) {
    }
}
