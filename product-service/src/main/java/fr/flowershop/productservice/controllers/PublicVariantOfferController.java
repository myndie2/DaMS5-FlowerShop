package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.dto.VariantOfferResponse;
import fr.flowershop.productservice.exceptions.VariantPriceProductNotFoundException;
import fr.flowershop.productservice.exceptions.VariantPriceVatNotFoundException;
import fr.flowershop.productservice.services.VariantPriceService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class PublicVariantOfferController {

    private final VariantPriceService prices;

    public PublicVariantOfferController(VariantPriceService prices) {
        this.prices = prices;
    }

    @GetMapping("/products/{productId}/variants/offers")
    public List<VariantOfferResponse> findOffers(@PathVariable UUID productId) {
        return prices.findPublicOffersByProductId(productId);
    }

    @ExceptionHandler({VariantPriceProductNotFoundException.class, VariantPriceVatNotFoundException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> handleNotFound(RuntimeException exception) {
        return Map.of("error", exception.getMessage());
    }
}
